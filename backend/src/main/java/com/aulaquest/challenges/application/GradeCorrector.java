package com.aulaquest.challenges.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.domain.Attempt;
import com.aulaquest.challenges.domain.Challenge;
import com.aulaquest.challenges.domain.ChallengesAccess;
import com.aulaquest.challenges.domain.GradeRevision;
import com.aulaquest.challenges.domain.Result;
import com.aulaquest.challenges.domain.port.Attempts;
import com.aulaquest.challenges.domain.port.ChallengeVersions;
import com.aulaquest.challenges.domain.port.GradeRevisions;
import com.aulaquest.challenges.domain.port.RowLocks;
import com.aulaquest.challenges.domain.rules.ChallengeSettings;
import com.aulaquest.challenges.domain.rules.CorrectionInput;
import com.aulaquest.challenges.domain.rules.CountedAttempt;
import com.aulaquest.challenges.domain.rules.GradeNotice;
import com.aulaquest.challenges.domain.rules.PrizeDue;
import com.aulaquest.challenges.domain.rules.ResultStatus;
import com.aulaquest.challenges.domain.rules.Rewards;
import com.aulaquest.challenges.domain.rules.Verdict;
import com.aulaquest.challenges.spi.AttemptKind;
import com.aulaquest.challenges.spi.AttemptStatus;
import com.aulaquest.challenges.spi.ChallengeResultStatus;
import com.aulaquest.challenges.spi.event.AttemptCorrected;
import com.aulaquest.challenges.spi.event.ChallengeResultChanged;
import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.courses.spi.FinalStatuses;
import com.aulaquest.economy.spi.AdjustmentReceipt;
import com.aulaquest.economy.spi.ChallengeStakes;
import com.aulaquest.economy.spi.LifeOutcome;
import com.aulaquest.economy.spi.SettlementAdjustment;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

/**
 * El único que cambia la nota de un intento ya corregido ({@code challenges-notas/spec.md}), y con ella lo que esa
 * nota dio: experiencia, resultado, monedas y vida, en una sola transacción.
 *
 * <p>Bloquea en el orden de todo {@code challenges} ({@link RowLocks}): el desafío para compartir, el resultado del
 * alumno, el intento, la cohorte para compartir y al final la cuenta de {@code economy}. Con eso bloqueado mira, en
 * orden: si el pedido ya se hizo (contesta lo mismo), la revisión que el docente estaba viendo, el estado del intento y
 * que el alumno siga cursando. La hora se toma después.
 *
 * <p>Las monedas y la vida solo se tocan si cambia aprobado o desaprobado: cuánto corresponde lo dice
 * {@link PrizeDue}, y {@code economy} mueve la diferencia con lo que el intento ya tiene pagado.
 */
@Service
public class GradeCorrector {

	static final int MAX_REVISIONS = 50;

	private final Attempts attempts;
	private final ChallengeVersions versions;
	private final GradeRevisions revisions;
	private final RowLocks locks;
	private final ChallengesGuard guard;
	private final CohortMemberships memberships;
	private final FinalStatuses finalStatuses;
	private final ChallengeStakes stakes;
	private final ApplicationEventPublisher events;
	private final Clock clock;

	public GradeCorrector(Attempts attempts, ChallengeVersions versions, GradeRevisions revisions, RowLocks locks,
			ChallengesGuard guard, CohortMemberships memberships, FinalStatuses finalStatuses, ChallengeStakes stakes, ApplicationEventPublisher events,
			Clock clock) {
		this.attempts = attempts;
		this.versions = versions;
		this.revisions = revisions;
		this.locks = locks;
		this.guard = guard;
		this.memberships = memberships;
		this.finalStatuses = finalStatuses;
		this.stakes = stakes;
		this.events = events;
		this.clock = clock;
	}

	/**
	 * @param id el identificador del pedido, que pone quien llama: repetirlo contesta lo mismo sin cambiar nada
	 * @param expectedRevision la revisión del intento que el docente estaba viendo; 0 si nunca se corrigió
	 * @param reason de 1 a 500 caracteres, recortado
	 */
	public record Command(UUID id, int expectedRevision, BigDecimal score, String reason) {
	}

	/** La nota antes o después, con el aviso si es la automática de un práctico. */
	public record Grade(BigDecimal score, boolean passed, GradeNotice gradeNotice) {
	}

	/**
	 * Lo que hizo un pedido.
	 *
	 * @param coinsMoved positivo si se acreditó, negativo si se sacó
	 * @param coinsNotRecovered lo que sigue sin poder sacársele a este intento
	 * @param xpMoved la diferencia de experiencia
	 * @param livesMoved las vidas movidas por este pedido: -1, 0 o 1
	 * @param otherPassedAttempt si otro intento normal tenía aprobado el desafío
	 * @param finalStatusLoaded si el alumno ya tiene la condición cargada, que no cambia sola
	 */
	public record Correction(UUID attemptId, int revision, Grade before, Grade after, BigDecimal coinsMoved,
			BigDecimal coinsNotRecovered, int xpMoved, int livesMoved, ChallengeResultStatus resultStatus,
			boolean otherPassedAttempt, boolean finalStatusLoaded) {
	}

	/**
	 * Pone la nota a un intento corregido. 404 si no existe o no puede verlo, 403 si lo ve y no puede corregir, 400 por
	 * los datos, 409 si el pedido choca con otro, con la revisión, con el estado del intento o si el alumno ya no cursa.
	 */
	@Transactional
	public Correction correct(AuthenticatedUser user, UUID attemptId, Command command) {
		return apply(user, attemptId, GradeRevision.Kind.CORRECTION, command, true);
	}

	/**
	 * La vista previa: valida, bloquea y calcula lo mismo que {@link #correct}, y deshace la transacción. No publica los
	 * eventos de {@code challenges}; los de {@code economy} no salen porque sus oyentes corren después del commit.
	 */
	@Transactional
	public Correction preview(AuthenticatedUser user, UUID attemptId, Command command) {
		TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
		return apply(user, attemptId, GradeRevision.Kind.CORRECTION, command, false);
	}

	/**
	 * Anula un intento ya corregido: deja de contar y se deshace lo que dio. Rechaza como {@link #correct}; además,
	 * 409 si ya está anulado. La nota de {@code command} no se usa.
	 */
	@Transactional
	public Correction annul(AuthenticatedUser user, UUID attemptId, Command command) {
		return apply(user, attemptId, GradeRevision.Kind.ANNULMENT, command, true);
	}

	/** La vista previa de {@link #annul}. */
	@Transactional
	public Correction previewAnnulment(AuthenticatedUser user, UUID attemptId, Command command) {
		TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
		return apply(user, attemptId, GradeRevision.Kind.ANNULMENT, command, false);
	}

	private Correction apply(AuthenticatedUser user, UUID attemptId, GradeRevision.Kind kind, Command command,
			boolean publish) {
		// Solo dice de qué alumno y desafío es: nada de lo que se lee acá se usa para decidir.
		Attempt found = attempts.findById(attemptId).orElseThrow(AttemptService::notFound);
		ChallengesAccess access = guard.of(found.cohortId(), user).access();
		if (!access.canSeeResults()) {
			throw AttemptService.notFound();
		}
		if (!access.canCorrect()) {
			throw ChallengesGuard.forbidden();
		}
		if (command.id() == null || command.expectedRevision() < 0) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Faltan el identificador o la revisión del pedido.");
		}
		boolean annulment = kind == GradeRevision.Kind.ANNULMENT;
		BigDecimal score = annulment ? null : CorrectionInput.score(command.score());
		String reason = CorrectionInput.reason(command.reason());

		Challenge challenge = locks.shareChallenge(found.challengeId()).orElseThrow(ChallengeService::notFound);
		Result result = locks.lockResult(found.challengeId(), found.studentId()).orElseThrow();
		Attempt attempt = locks.lockAttempt(attemptId).orElseThrow();
		var done = revisions.findByRequestId(command.id());
		if (done.isPresent()) {
			if (!done.get().sameRequest(attemptId, kind, command.expectedRevision(), score, reason)) {
				throw conflict("Ese identificador ya se usó con otro contenido.");
			}
			return answer(challenge, attempt, done.get());
		}
		requireChangeable(attempt, command.expectedRevision(), score);
		if (!memberships.confirmStudying(attempt.cohortId(), attempt.studentId())) {
			throw conflict("La cohorte está archivada o el alumno ya no la cursa.");
		}
		// En microsegundos, como lo guarda PostgreSQL, y después de todos los bloqueos.
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);

		ChallengeSettings settings = versions.findById(attempt.versionId()).orElseThrow().settings();
		GradeRevision.Mark before = new GradeRevision.Mark(attempt.score(), attempt.passed(), attempt.xpAwarded());
		boolean passedElsewhere = !attempt.isRecovery()
				&& attempts.existsByChallengeIdAndStudentIdAndKindAndPassedTrueAndAnnulledAtIsNullAndIdNot(
						attempt.challengeId(), attempt.studentId(), AttemptKind.NORMAL, attemptId);
		boolean keptPass = RecoveryPass.gave(attempts, result);
		Change change = annulment ? annulled(challenge, attempt, command.id(), user)
				: corrected(challenge, settings, attempt, command.id(), score, passedElsewhere);
		attempts.saveAndFlush(attempt);

		ChallengeResultStatus previous = result.status();
		recount(result, settings, keptPass, now);
		if (annulment) {
			result.annulled(attempts.countByChallengeIdAndStudentIdAndAnnulledAtIsNull(result.challengeId(),
					result.studentId()), now);
		}
		GradeRevision revision = revisions.saveAndFlush(new GradeRevision(command.id(), attemptId, attempt.revision(),
				kind, reason, before, change.after(),
				new GradeRevision.Effect(change.coinsMoved().setScale(2), attempt.unrecoveredCoins().setScale(2),
						change.livesMoved(),
						result.status(), passedElsewhere),
				user.accountId(), now));

		if (publish) {
			UUID organization = TenantScope.current().orElseThrow();
			events.publishEvent(new AttemptCorrected(organization, attemptId, command.id(), attempt.cohortId(),
					attempt.challengeId(), attempt.studentId(), annulment, now));
			if (previous != result.status()) {
				events.publishEvent(new ChallengeResultChanged(organization, attempt.cohortId(), attempt.challengeId(),
						attempt.studentId(), previous, result.status(), result.countedScore(), now));
			}
		}
		return answer(challenge, attempt, revision);
	}

	private void requireChangeable(Attempt attempt, int expectedRevision, BigDecimal score) {
		if (attempt.revision() != expectedRevision) {
			throw new ProblemException(ProblemType.CONFLICT, "Otro cambió la nota: el intento va por la revisión "
					+ attempt.revision() + ".", Map.of("revision", attempt.revision()));
		}
		if (attempt.status() != AttemptStatus.GRADED) {
			throw conflict(attempt.isGradingPending() ? "El intento está en corrección."
					: "Solo se corrige o anula un intento ya corregido.");
		}
		if (attempt.isAnnulled()) {
			throw conflict("El intento está anulado.");
		}
		if (score != null && attempt.score().compareTo(score) == 0) {
			throw conflict("El intento ya tiene esa nota.");
		}
		if (attempt.revision() >= MAX_REVISIONS) {
			throw conflict("El intento ya se cambió " + MAX_REVISIONS + " veces.");
		}
	}

	/** Cómo quedó la nota y lo que se movió. */
	private record Change(GradeRevision.Mark after, BigDecimal coinsMoved, int livesMoved) {
	}

	private Change corrected(Challenge challenge, ChallengeSettings settings, Attempt attempt, UUID requestId,
			BigDecimal score, boolean passedElsewhere) {
		boolean passed = Verdict.passed(score, settings.approvalThreshold());
		boolean verdictChanged = passed != attempt.passed();
		// Si el veredicto no cambia, lo que valía al cerrarlo sigue valiendo.
		boolean suppressed = verdictChanged ? passedElsewhere : attempt.rewardsSuppressed();
		int xp = passed && !suppressed && !attempt.isRecovery() ? Rewards.xp(attempt.rewardXpMax(), score) : 0;
		attempt.correct(score, passed, xp, suppressed);
		GradeRevision.Mark after = new GradeRevision.Mark(score, passed, xp);
		if (!verdictChanged) {
			return new Change(after, BigDecimal.ZERO, 0);
		}
		int due = PrizeDue.coins(passed, attempt.rewardCoins(),
				attempts.unrecoveredCoins(attempt.challengeId(), attempt.studentId(), attempt.id()), passedElsewhere);
		LifeOutcome life = attempt.isRecovery() ? passed ? LifeOutcome.RECOVERED : LifeOutcome.NOT_RECOVERED
				: passed ? LifeOutcome.NOT_LOST : LifeOutcome.LOST;
		return adjusted(challenge, attempt, requestId, passed, due, life, after);
	}

	/**
	 * Anular no le corresponde nada. Las monedas se sacan solo si estaba aprobado: en uno desaprobado no cambia el
	 * veredicto, así que a {@code economy} se le dice que no saque ({@code passed}) y solo acomoda la vida. La vida,
	 * como en la tabla de la spec: el que aprobó la pierde si la puso en juego, el que la había perdido la recupera
	 * (también si está aprobado y no se la pudieron devolver al corregir), y uno de recuperación pierde la que dio.
	 */
	private Change annulled(Challenge challenge, Attempt attempt, UUID requestId, AuthenticatedUser user) {
		boolean wasPassed = attempt.passed();
		GradeRevision.Mark after = new GradeRevision.Mark(attempt.score(), false, 0);
		attempt.annul(user.accountId(), clock.instant().truncatedTo(ChronoUnit.MICROS));
		if (attempt.isRecovery()) {
			return adjusted(challenge, attempt, requestId, false, 0, LifeOutcome.NOT_RECOVERED, after);
		}
		return adjusted(challenge, attempt, requestId, !wasPassed, 0,
				wasPassed && !Boolean.TRUE.equals(attempt.lifeLost()) ? LifeOutcome.LOST : LifeOutcome.NOT_LOST, after);
	}

	/** La cuenta, lo último que se bloquea. */
	private Change adjusted(Challenge challenge, Attempt attempt, UUID requestId, boolean passed, int due,
			LifeOutcome life, GradeRevision.Mark after) {
		AdjustmentReceipt receipt = stakes.adjust(new SettlementAdjustment(requestId, attempt.id(), attempt.cohortId(),
				attempt.studentId(), passed, BigDecimal.valueOf(due), life, challenge.title()));
		attempt.adjusted(receipt.coinsKept(), receipt.livesMoved());
		return new Change(after, receipt.coinsMoved(), receipt.livesMoved());
	}

	/** El resultado, de nuevo desde los intentos corregidos del alumno en el desafío ({@link RecoveryPass}). */
	private void recount(Result result, ChallengeSettings settings, boolean keptPass, Instant now) {
		List<Attempt> graded = RecoveryPass.counting(attempts.findByChallengeIdAndStudentIdAndStatusAndAnnulledAtIsNull(
				result.challengeId(), result.studentId(), AttemptStatus.GRADED), keptPass);
		List<CountedAttempt.Graded> counted = graded.stream()
				.map(a -> new CountedAttempt.Graded(a.id(), a.number(), a.score(), Boolean.TRUE.equals(a.passed())))
				.toList();
		// Lo conservado no cambia de fecha: es la que dice que lo dio una recuperación.
		Instant earliestPass = keptPass ? null : graded.stream().filter(a -> Boolean.TRUE.equals(a.passed())).map(Attempt::closedAt)
				.min(Instant::compareTo).orElse(null);
		CountedAttempt.Graded chosen = settings.countedAttempt().select(counted).orElse(null);
		result.correct(ResultStatus.of(keptPass || earliestPass != null, counted.size(), settings.retries()),
				chosen == null ? null : chosen.id(), chosen == null ? null : chosen.score(), earliestPass, now);
	}

	/** La respuesta sale de la revisión guardada: repetir el pedido contesta lo mismo. */
	private Correction answer(Challenge challenge, Attempt attempt, GradeRevision revision) {
		GradeRevision.Mark before = revision.before();
		GradeRevision.Mark after = revision.after();
		GradeRevision.Effect effect = revision.effect();
		boolean annulment = revision.kind() == GradeRevision.Kind.ANNULMENT;
		return new Correction(revision.attemptId(), revision.number(),
				new Grade(before.score(), before.passed(),
						GradeNotice.of(challenge.kind(), before.score(), true, revision.number() > 1)),
				new Grade(after.score(), after.passed(), GradeNotice.of(challenge.kind(), after.score(), true, !annulment || revision.number() > 1)),
				effect.coinsMoved(), effect.coinsNotRecovered(), after.xp() - before.xp(), effect.livesMoved(),
				effect.resultStatus(), effect.otherPassedAttempt(),
				finalStatuses.of(attempt.cohortId(), List.of(attempt.studentId())).containsKey(attempt.studentId()));
	}

	private static ProblemException conflict(String detail) {
		return new ProblemException(ProblemType.CONFLICT, detail);
	}
}
