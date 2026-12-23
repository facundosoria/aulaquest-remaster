package com.aulaquest.theoretical.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.aulaquest.challenges.spi.AttemptCompletion;
import com.aulaquest.challenges.spi.AttemptDirectory;
import com.aulaquest.challenges.spi.AttemptStatus;
import com.aulaquest.challenges.spi.AttemptView;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.theoretical.domain.AttemptQuestion;
import com.aulaquest.theoretical.domain.ManualGrading;
import com.aulaquest.theoretical.domain.TheoreticalAccess;
import com.aulaquest.theoretical.domain.port.Answers;
import com.aulaquest.theoretical.domain.port.AttemptQuestions;
import com.aulaquest.theoretical.domain.port.QuestionVersions;
import com.aulaquest.theoretical.domain.port.TheoreticalLocks;
import com.aulaquest.theoretical.domain.rules.GradingRules;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * El guardado del docente: corrige las abiertas de un intento y lo publica. Son dos transacciones porque
 * {@code AttemptCompletion.complete} abre la suya y quien lo llama no puede tener filas bloqueadas:
 *
 * <ol>
 *   <li>Con la fila de la corrección bloqueada y releída: valida y guarda puntos, devoluciones y quién corrigió. El
 *       primero gana; repetir lo mismo no cambia nada y otra cosa es 409.</li>
 *   <li>{@code complete}, que cierra el intento (o no hace nada si ya está cerrado), y después se anota hecho.</li>
 * </ol>
 *
 * <p>Si la segunda falla, la nota queda guardada y sin publicar: repetir el mismo guardado la publica. El orden de los
 * bloqueos no cambia: acá solo se bloquea la fila de la corrección, y se suelta antes de {@code complete}.
 */
@Service
public class ManualGradingService {

	private final AttemptDirectory attempts;
	private final AttemptCompletion completion;
	private final AttemptQuestions attemptQuestions;
	private final QuestionVersions versions;
	private final Answers answers;
	private final TheoreticalLocks locks;
	private final TheoreticalGuard guard;
	private final TransactionTemplate transaction;
	private final Clock clock;

	public ManualGradingService(AttemptDirectory attempts, AttemptCompletion completion,
			AttemptQuestions attemptQuestions, QuestionVersions versions, Answers answers, TheoreticalLocks locks,
			TheoreticalGuard guard, PlatformTransactionManager transactions, Clock clock) {
		this.attempts = attempts;
		this.completion = completion;
		this.attemptQuestions = attemptQuestions;
		this.versions = versions;
		this.answers = answers;
		this.locks = locks;
		this.guard = guard;
		this.transaction = new TransactionTemplate(transactions);
		this.clock = clock;
	}

	/** @return cómo quedó el intento: {@code GRADED}, o {@code CANCELLED} si el alumno ya no cursa */
	public AttemptStatus grade(AuthenticatedUser user, UUID attemptId, List<GradingRules.Score> scores) {
		// El permiso se revisa antes que el cuerpo y el estado: quien no puede corregir no se entera de ninguno.
		transaction.executeWithoutResult(status -> guard.require(attempt(attemptId).cohortId(), user,
				TheoreticalAccess::canGrade));
		transaction.executeWithoutResult(status -> save(user, attemptId, scores));
		completion.complete(attemptId);
		transaction.executeWithoutResult(status -> locks.lockGrading(attemptId).orElseThrow().done(now()));
		return attempt(attemptId).status();
	}

	private void save(AuthenticatedUser user, UUID attemptId, List<GradingRules.Score> scores) {
		ManualGrading grading = locks.lockGrading(attemptId).orElseThrow(ManualGradingService::notPending);
		List<AttemptQuestion> asked = attemptQuestions.findByAttemptIdOrderByPosition(attemptId);
		List<AttemptQuestion> open = OpenQuestions.answered(asked,
				versions.findByIdIn(asked.stream().map(AttemptQuestion::questionVersionId).toList()),
				answers.findByAttemptId(attemptId));
		Map<Integer, GradingRules.Mark> marks = GradingRules.check(scores,
				open.stream().collect(Collectors.toMap(AttemptQuestion::position, AttemptQuestion::points)));
		if (grading.isGraded()) {
			boolean same = open.stream()
					.allMatch(q -> marks.get(q.position()).sameAs(q.earned(), q.feedback()));
			if (!same) {
				throw new ProblemException(ProblemType.CONFLICT, "El intento ya se corrigió con otro contenido.");
			}
			return;
		}
		if (attempt(attemptId).status() != AttemptStatus.OPEN) {
			throw notPending();
		}
		open.forEach(q -> q.mark(marks.get(q.position()).points(), marks.get(q.position()).feedback()));
		grading.grade(user.accountId(), now());
	}

	private AttemptView attempt(UUID attemptId) {
		return attempts.find(attemptId)
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No existe ese intento."));
	}

	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}

	private static ProblemException notPending() {
		return new ProblemException(ProblemType.CONFLICT, "El intento no está en corrección.");
	}
}
