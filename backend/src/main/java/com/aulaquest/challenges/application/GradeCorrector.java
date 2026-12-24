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
	private final ChallengeStakes stakes;
	private final ApplicationEventPublisher events;
	private final Clock clock;

	public GradeCorrector(Attempts attempts, ChallengeVersions versions, GradeRevisions revisions, RowLocks locks,
			ChallengesGuard guard, CohortMemberships memberships, ChallengeStakes stakes, ApplicationEventPublisher events,
			Clock clock) {
		this.attempts = attempts;
		this.versions = versions;
		this.revisions = revisions;
		this.locks = locks;
		this.guard = guard;
		this.memberships = memberships;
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
	 */
	public record Correction(UUID attemptId, int revision, Grade before, Grade after, BigDecimal coinsMoved,
			BigDecimal coinsNotRecovered, int xpMoved, int livesMoved, ChallengeResultStatus resultStatus,
			boolean otherPassedAttempt) {
	}

	/**
	 * Pone la nota a un intento corregido. 404 si no existe o no puede verlo, 403 si lo ve y no puede corregir, 400 por
	 * los datos, 409 si el pedido choca con otro, con la revisión, con el estado del intento o si el alumno ya no cursa.
	 */
	@Transactional
	public Correction correct(AuthenticatedUser user, UUID attemptId, Command command) {
		return apply(user, attemptId, command, true);
	}

	/**
	 * La vista previa: valida, bloquea y calcula lo mismo que {@link #correct}, y deshace la transacción. No publica los
	 * eventos de {@code challenges}; los de {@code economy} no salen porque sus oyentes corren después del commit.
	 */
	@Transactional
	public Correction preview(AuthenticatedUser user, UUID attemptId, Command command) {
		TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
		return apply(user, attemptId, command, false);
	}

	private Correction apply(AuthenticatedUser user, UUID attemptId, Command command, boolean publish) {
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
		BigDecimal score = CorrectionInput.score(command.score());
		String reason = CorrectionInput.reason(command.reason());

		Challenge challenge = locks.shareChallenge(found.challengeId()).orElseThrow(ChallengeService::notFound);
		Result result = locks.lockResult(found.challengeId(), found.studentId()).orElseThrow();
		Attempt attempt = locks.lockAttempt(attemptId).orElseThrow();
		var done = revisions.findByRequestId(command.id());
		if (done.isPresent()) {
			if (!done.get().sameRequest(attemptId, GradeRevision.Kind.CORRECTION, command.expectedRevision(), score,
					reason)) {
				throw conflict("Ese identificador ya se usó con otro contenido.");
			}
			return answer(challenge, done.get());
		}
		requireCorrectable(attempt, command.expectedRevision(), score);
		if (!memberships.confirmStudying(attempt.cohortId(), attempt.studentId())) {
			throw conflict("La cohorte está archivada o el alumno ya no la cursa.");
		}
		// En microsegundos, como lo guarda PostgreSQL, y después de todos los bloqueos.
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);

		ChallengeSettings settings = versions.findById(attempt.versionId()).orElseThrow().settings();
		GradeRevision.Mark before = new GradeRevision.Mark(attempt.score(), attempt.passed(), attempt.xpAwarded());
		boolean passed = Verdict.passed(score, settings.approvalThreshold());
		boolean verdictChanged = passed != before.passed();
		boolean passedElsewhere = !attempt.isRecovery()
				&& attempts.existsByChallengeIdAndStudentIdAndKindAndPassedTrueAndIdNot(attempt.challengeId(),
						attempt.studentId(), AttemptKind.NORMAL, attemptId);
		// Si el veredicto no cambia, lo que valía al cerrarlo sigue valiendo.
		boolean suppressed = verdictChanged ? passedElsewhere : attempt.rewardsSuppressed();
		int xp = passed && !suppressed && !attempt.isRecovery() ? Rewards.xp(attempt.rewardXpMax(), score) : 0;
		attempt.correct(score, passed, xp, suppressed);

		BigDecimal coinsMoved = BigDecimal.ZERO;
		int livesMoved = 0;
		if (verdictChanged) {
			AdjustmentReceipt receipt = adjust(challenge, attempt, command.id(), passedElsewhere);
			attempt.adjusted(receipt.coinsKept(), receipt.livesMoved());
			coinsMoved = receipt.coinsMoved();
			livesMoved = receipt.livesMoved();
		}
		attempts.saveAndFlush(attempt);

		ChallengeResultStatus previous = result.status();
		recount(result, settings, now);
		GradeRevision revision = revisions.saveAndFlush(new GradeRevision(command.id(), attemptId, attempt.revision(),
				GradeRevision.Kind.CORRECTION, reason, before, new GradeRevision.Mark(score, passed, xp),
				new GradeRevision.Effect(coinsMoved.setScale(2), attempt.unrecoveredCoins().setScale(2), livesMoved,
						result.status(), passedElsewhere),
				user.accountId(), now));

		if (publish) {
			UUID organization = TenantScope.current().orElseThrow();
			events.publishEvent(new AttemptCorrected(organization, attemptId, command.id(), attempt.cohortId(),
					attempt.challengeId(), attempt.studentId(), false, now));
			if (previous != result.status()) {
				events.publishEvent(new ChallengeResultChanged(organization, attempt.cohortId(), attempt.challengeId(),
						attempt.studentId(), previous, result.status(), result.countedScore(), now));
			}
		}
		return answer(challenge, revision);
	}

	private void requireCorrectable(Attempt attempt, int expectedRevision, BigDecimal score) {
		if (attempt.revision() != expectedRevision) {
			throw new ProblemException(ProblemType.CONFLICT, "Otro cambió la nota: el intento va por la revisión "
					+ attempt.revision() + ".", Map.of("revision", attempt.revision()));
		}
		if (attempt.status() != AttemptStatus.GRADED) {
			throw conflict(attempt.isGradingPending() ? "El intento está en corrección."
					: "Solo se corrige un intento ya corregido.");
		}
		if (attempt.score().compareTo(score) == 0) {
			throw conflict("El intento ya tiene esa nota.");
		}
		if (attempt.revision() >= MAX_REVISIONS) {
			throw conflict("El intento ya se corrigió " + MAX_REVISIONS + " veces.");
		}
	}

	/** La cuenta, lo último que se bloquea: lo que corresponde ahora y cómo tiene que quedar la vida. */
	private AdjustmentReceipt adjust(Challenge challenge, Attempt attempt, UUID requestId, boolean passedElsewhere) {
		boolean passed = attempt.passed();
		int due = PrizeDue.coins(passed, attempt.rewardCoins(),
				attempts.unrecoveredCoins(attempt.challengeId(), attempt.studentId(), attempt.id()), passedElsewhere);
		LifeOutcome life = attempt.isRecovery() ? passed ? LifeOutcome.RECOVERED : LifeOutcome.NOT_RECOVERED
				: passed ? LifeOutcome.NOT_LOST : LifeOutcome.LOST;
		return stakes.adjust(new SettlementAdjustment(requestId, attempt.id(), attempt.cohortId(), attempt.studentId(),
				passed, BigDecimal.valueOf(due), life, challenge.title()));
	}

	/** El resultado, de nuevo desde todos los intentos corregidos del alumno en el desafío. */
	private void recount(Result result, ChallengeSettings settings, Instant now) {
		List<Attempt> graded = attempts.findByChallengeIdAndStudentIdAndStatus(result.challengeId(),
				result.studentId(), AttemptStatus.GRADED);
		List<CountedAttempt.Graded> counted = graded.stream()
				.map(a -> new CountedAttempt.Graded(a.id(), a.number(), a.score(), Boolean.TRUE.equals(a.passed())))
				.toList();
		Instant earliestPass = graded.stream().filter(a -> Boolean.TRUE.equals(a.passed())).map(Attempt::closedAt)
				.min(Instant::compareTo).orElse(null);
		CountedAttempt.Graded chosen = settings.countedAttempt().select(counted).orElse(null);
		result.correct(ResultStatus.of(earliestPass != null, counted.size(), settings.retries()),
				chosen == null ? null : chosen.id(), chosen == null ? null : chosen.score(), earliestPass, now);
	}

	/** La respuesta sale de la revisión guardada: repetir el pedido contesta lo mismo. */
	private static Correction answer(Challenge challenge, GradeRevision revision) {
		GradeRevision.Mark before = revision.before();
		GradeRevision.Mark after = revision.after();
		GradeRevision.Effect effect = revision.effect();
		return new Correction(revision.attemptId(), revision.number(),
				new Grade(before.score(), before.passed(),
						GradeNotice.of(challenge.kind(), before.score(), true, revision.number() > 1)),
				new Grade(after.score(), after.passed(), GradeNotice.of(challenge.kind(), after.score(), true, true)),
				effect.coinsMoved(), effect.coinsNotRecovered(), after.xp() - before.xp(), effect.livesMoved(),
				effect.resultStatus(), effect.otherPassedAttempt());
	}

	private static ProblemException conflict(String detail) {
		return new ProblemException(ProblemType.CONFLICT, detail);
	}
}
