package com.aulaquest.ai.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;

import com.aulaquest.ai.domain.QuotaCounter;
import com.aulaquest.ai.domain.TutorMessage;
import com.aulaquest.ai.domain.port.QuotaCounters;
import com.aulaquest.ai.domain.port.TutorMessages;
import com.aulaquest.ai.domain.rules.ReplyCleaner;
import com.aulaquest.ai.spi.AiActor;
import com.aulaquest.ai.spi.AiFunction;
import com.aulaquest.ai.spi.AiGateway;
import com.aulaquest.ai.spi.AiProblem;
import com.aulaquest.ai.spi.AiReply;
import com.aulaquest.ai.spi.AiRequest;
import com.aulaquest.ai.spi.AiTurn;
import com.aulaquest.ai.spi.PersonText;
import com.aulaquest.challenges.spi.AttemptDirectory;
import com.aulaquest.challenges.spi.AttemptLocks;
import com.aulaquest.challenges.spi.AttemptView;
import com.aulaquest.challenges.spi.ChallengeDirectory;
import com.aulaquest.challenges.spi.ChallengeKind;
import com.aulaquest.challenges.spi.ChallengeSummary;
import com.aulaquest.courses.spi.CohortRoster;
import com.aulaquest.courses.spi.RosterStudent;
import com.aulaquest.identity.spi.AccountDirectory;
import com.aulaquest.identity.spi.AccountSummary;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.page.Pages;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * El tutor de un intento práctico. Escribirle: el intento es del alumno, que cursa la cohorte, de un desafío
 * práctico, abierto, en hora y sin corrección en curso, con la IA y el tutor prendidos y con lugar en el tope del
 * desafío de hoy. El mensaje, los últimos turnos y el título salen por {@link AiGateway}, que los sanea con los datos
 * de quien escribe.
 *
 * <p><b>No es transaccional</b>: la llamada al modelo corre sin transacción ni bloqueos. El tope por desafío se
 * decide con el contador del usuario bloqueado, antes de llamar (para no gastar) y otra vez al guardar (es el que
 * vale: entre las dos puede haberse guardado otro mensaje). Los dos turnos se guardan juntos y solo si hubo
 * respuesta.
 */
@Service
public class TutorService {

	/** En code points. */
	static final int MAX_MESSAGE = 2_000;

	/** Un turno de la conversación; {@code role} es {@code STUDENT} o {@code TUTOR}. */
	public record Line(UUID id, String role, String text, Instant createdAt) {

		static Line of(TutorMessage message) {
			return new Line(message.id(), message.role().name(), message.text(), message.createdAt());
		}

		@Override
		public String toString() {
			return "Line[" + role + ", texto oculto]";
		}
	}

	public record Exchange(Line studentMessage, Line reply, boolean truncated, int remainingToday,
			int remainingInChallenge) {
	}

	private final AttemptDirectory attempts;
	private final AttemptLocks attemptLocks;
	private final ChallengeDirectory challenges;
	private final CohortRoster roster;
	private final AccountDirectory accounts;
	private final SettingsService settings;
	private final AiGateway gateway;
	private final TutorMessages messages;
	private final QuotaCounters counters;
	private final TransactionTemplate transaction;
	private final Clock clock;

	public TutorService(AttemptDirectory attempts, AttemptLocks attemptLocks, ChallengeDirectory challenges,
			CohortRoster roster, AccountDirectory accounts, SettingsService settings, AiGateway gateway,
			TutorMessages messages, QuotaCounters counters, PlatformTransactionManager transactions, Clock clock) {
		this.attempts = attempts;
		this.attemptLocks = attemptLocks;
		this.challenges = challenges;
		this.roster = roster;
		this.accounts = accounts;
		this.settings = settings;
		this.gateway = gateway;
		this.messages = messages;
		this.counters = counters;
		this.transaction = new TransactionTemplate(transactions);
		this.clock = clock;
	}

	/**
	 * @throws ProblemException {@code validation-error}, {@code not-found}, {@code forbidden},
	 *     {@code tutor-not-available}, {@code ai-disabled}, {@code ai-quota-exceeded} o {@code ai-unavailable}
	 */
	public Exchange send(UUID studentId, UUID attemptId, String message) {
		requireValid(message);
		AttemptView attempt = owned(studentId, attemptId);
		// La lista de quienes cursan dice a la vez si cursa y con qué legajo: el retirado no está.
		RosterStudent student = roster.validatedStudents(attempt.cohortId()).stream()
				.filter(enrolled -> enrolled.accountId().equals(studentId)).findFirst()
				.orElseThrow(() -> new ProblemException(ProblemType.FORBIDDEN, "No cursás esa cohorte."));
		ChallengeSummary challenge = challenges.find(attempt.challengeId()).orElseThrow();
		if (challenge.kind() != ChallengeKind.PRACTICAL) {
			throw notAvailable();
		}
		requireOpen(studentId, attemptId);
		SettingsView own = settings.get();
		if (!own.enabled() || !own.tutorEnabled()) {
			throw new ProblemException(AiProblem.AI_DISABLED, "El tutor está apagado en esta organización.");
		}
		int perChallenge = own.limits().tutorMessagesPerChallenge();
		withUserLocked(studentId, (counter, now) -> usedToday(studentId, challenge.id(), perChallenge, now));

		AiReply reply = gateway.complete(new AiActor(studentId), request(student, challenge, attemptId, message));

		return withUserLocked(studentId, (counter, now) -> {
			long used = usedToday(studentId, challenge.id(), perChallenge, now);
			Instant at = now.truncatedTo(ChronoUnit.MICROS);
			Line asked = save(attemptId, challenge.id(), studentId, TutorMessage.Role.STUDENT, message, at);
			Line answered = save(attemptId, challenge.id(), studentId, TutorMessage.Role.TUTOR, reply.text(), at);
			int calls = counter.counter().spent().calls() + counter.counter().reserved().calls();
			return new Exchange(asked, answered, reply.truncated(),
					Math.max(0, own.limits().userDailyCalls() - calls), Math.toIntExact(perChallenge - used - 1));
		});
	}

	/** La conversación de un intento propio, del turno más viejo al más nuevo, en cualquier estado del intento. */
	public Page<Line> conversation(UUID studentId, UUID attemptId, int page, int size) {
		// A igual hora va primero el alumno (orden alfabético del papel).
		var pageable = Pages.request(page, size, Sort.by("createdAt", "role", "id"));
		owned(studentId, attemptId);
		return messages.findByAttemptId(attemptId, pageable).map(Line::of);
	}

	private static void requireValid(String message) {
		if (message == null || !ReplyCleaner.hasSomethingToRead(message)
				|| message.codePointCount(0, message.length()) > MAX_MESSAGE
				|| message.codePoints().anyMatch(code -> code == 0 || (code >= 0xD800 && code <= 0xDFFF))) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El mensaje no es válido.",
					Map.of("errors", Map.of("message", "De 1 a " + MAX_MESSAGE + " caracteres de texto.")));
		}
	}

	/** El de otro alumno, u otra organización, no existe. */
	private AttemptView owned(UUID studentId, UUID attemptId) {
		return attempts.find(attemptId).filter(found -> found.studentId().equals(studentId))
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No existe ese intento."));
	}

	/** Abierto, en hora (aunque la tarea de vencimiento no haya pasado) y sin corrección en curso. */
	private void requireOpen(UUID studentId, UUID attemptId) {
		try {
			transaction.executeWithoutResult(status -> attemptLocks.lockOpen(attemptId, studentId));
		} catch (ProblemException closed) {
			if (closed.type() != ProblemType.ATTEMPT_CLOSED) {
				throw closed;
			}
			throw notAvailable();
		}
	}

	private static ProblemException notAvailable() {
		return new ProblemException(AiProblem.TUTOR_NOT_AVAILABLE,
				"El tutor está disponible solo en un intento práctico abierto.");
	}

	private AiRequest request(RosterStudent student, ChallengeSummary challenge, UUID attemptId, String message) {
		AccountSummary account = accounts.find(student.accountId()).orElseThrow();
		List<AiTurn> turns = new ArrayList<>(messages
				.findByAttemptIdOrderByCreatedAtDescRoleDesc(attemptId, Limit.of(6)).reversed().stream()
				.map(turn -> new AiTurn(turn.role() == TutorMessage.Role.STUDENT ? AiTurn.Role.PERSON
						: AiTurn.Role.MODEL, turn.text()))
				.toList());
		turns.add(new AiTurn(AiTurn.Role.PERSON, message));
		return new AiRequest(AiFunction.TUTOR, InstructionCatalog.TUTOR,
				List.of("Título del desafío: " + challenge.title()), turns,
				new PersonText(account.firstNames(), account.lastNames(), account.email(), student.studentNumber()));
	}

	/**
	 * Cuántos mensajes lleva hoy en el desafío; con el contador del usuario ya bloqueado.
	 *
	 * @throws ProblemException {@code ai-quota-exceeded} si no le queda ninguno
	 */
	private long usedToday(UUID studentId, UUID challengeId, int limit, Instant now) {
		LocalDate today = dayOf(now);
		long used = messages.countByStudentIdAndChallengeIdAndRoleAndCreatedAtGreaterThanEqual(studentId, challengeId,
				TutorMessage.Role.STUDENT, today.atStartOfDay(ZoneOffset.UTC).toInstant());
		if (used >= limit) {
			Duration wait = Duration.between(now, today.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant());
			throw new ProblemException(AiProblem.AI_QUOTA_EXCEEDED,
					"Llegaste al tope de mensajes al tutor en este desafío por hoy.",
					Map.of("retryAfterSeconds", Math.max(1, wait.plusNanos(999_999_999).toSeconds())));
		}
		return used;
	}

	/**
	 * Una transacción corta con el contador de hoy del usuario bloqueado: todo lo que hace ese alumno pasa por él.
	 * La hora se toma después del bloqueo.
	 */
	private <T> T withUserLocked(UUID studentId, BiFunction<QuotaCounter, Instant, T> work) {
		try {
			return lockUserAndRun(studentId, work);
		} catch (DataIntegrityViolationException createdByAnother) {
			// Dos a la vez creando el contador del día: ya existe.
			return lockUserAndRun(studentId, work);
		}
	}

	private <T> T lockUserAndRun(UUID studentId, BiFunction<QuotaCounter, Instant, T> work) {
		return transaction.execute(status -> {
			LocalDate day = dayOf(clock.instant());
			while (true) {
				QuotaCounter counter = counters.lockUser(day, studentId, clock.instant());
				Instant now = clock.instant();
				if (dayOf(now).equals(day)) {
					return work.apply(counter, now);
				}
				day = dayOf(now);
			}
		});
	}

	private Line save(UUID attemptId, UUID challengeId, UUID studentId, TutorMessage.Role role, String text,
			Instant at) {
		return Line.of(messages.save(new TutorMessage(attemptId, challengeId, studentId, role, text, at)));
	}

	private static LocalDate dayOf(Instant instant) {
		return LocalDate.ofInstant(instant, ZoneOffset.UTC);
	}
}
