package com.aulaquest.challenges.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.challenges.domain.Attempt;
import com.aulaquest.challenges.domain.Challenge;
import com.aulaquest.challenges.domain.Result;
import com.aulaquest.challenges.domain.port.Attempts;
import com.aulaquest.challenges.domain.port.ChallengeVersions;
import com.aulaquest.challenges.domain.port.Challenges;
import com.aulaquest.challenges.domain.rules.ChallengeSettings;
import com.aulaquest.challenges.domain.rules.CountedAttempt;
import com.aulaquest.challenges.domain.rules.ResultStatus;
import com.aulaquest.challenges.domain.rules.Rewards;
import com.aulaquest.challenges.domain.rules.Verdict;
import com.aulaquest.challenges.spi.AttemptStatus;
import com.aulaquest.challenges.spi.ChallengeContent;
import com.aulaquest.challenges.spi.ChallengeResultStatus;
import com.aulaquest.challenges.spi.ClosedBy;
import com.aulaquest.challenges.spi.event.AttemptGraded;
import com.aulaquest.challenges.spi.event.ChallengeResultChanged;
import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.economy.spi.ChallengeSettlement;
import com.aulaquest.economy.spi.ChallengeStakes;
import com.aulaquest.economy.spi.LifeRecovery;
import com.aulaquest.economy.spi.SettlementReceipt;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * El único que cierra un intento: la entrega, la tarea de vencimiento y el primer acceso a un intento
 * vencido pasan por acá. Recibe el resultado y el intento ya bloqueados (en ese orden) y decide: si el
 * alumno ya no cursa, cancelado y la vida liberada; si no, la nota del contenido, el veredicto, el premio,
 * la liquidación con {@code economy} (lo último que se bloquea), la vida que devuelve uno de recuperación
 * aprobado y el resultado del alumno.
 */
@Component
class AttemptCloser {

	private final Challenges challenges;
	private final ChallengeVersions versions;
	private final Attempts attempts;
	private final ChallengeContents contents;
	private final CohortMemberships memberships;
	private final ChallengeStakes stakes;
	private final ApplicationEventPublisher events;

	AttemptCloser(Challenges challenges, ChallengeVersions versions, Attempts attempts, ChallengeContents contents,
			CohortMemberships memberships, ChallengeStakes stakes, ApplicationEventPublisher events) {
		this.challenges = challenges;
		this.versions = versions;
		this.attempts = attempts;
		this.contents = contents;
		this.memberships = memberships;
		this.stakes = stakes;
		this.events = events;
	}

	/** Con el intento abierto: un cerrado se devuelve como estaba, sin tocar nada. */
	@Transactional(propagation = Propagation.MANDATORY)
	void close(Result result, Attempt attempt, ClosedBy by, Instant now) {
		if (!attempt.isOpen()) {
			return;
		}
		if (!memberships.isValidatedStudent(attempt.cohortId(), attempt.studentId())) {
			attempt.cancel(by, now);
			if (attempt.lifeAtStake()) {
				stakes.releaseLife(attempt.cohortId(), attempt.studentId(), attempt.id());
			}
			attempts.saveAndFlush(attempt);
			return;
		}
		Challenge challenge = challenges.findById(attempt.challengeId()).orElseThrow();
		ChallengeSettings settings = versions.findById(attempt.versionId()).orElseThrow().settings();
		ChallengeContent content = contents.forKind(challenge.kind()).orElseThrow(
				() -> new IllegalStateException("Sin contenido para corregir un desafío " + challenge.kind()));
		BigDecimal score = content.grade(attempt.id());
		boolean passed = Verdict.passed(score, settings.approvalThreshold());
		Rewards.Award award = Rewards.award(passed, attempt.rewardsSuppressed(), attempt.rewardCoins(),
				attempt.rewardXpMax(), score);
		SettlementReceipt receipt = stakes.settle(new ChallengeSettlement(attempt.cohortId(), attempt.studentId(),
				attempt.id(), passed, BigDecimal.valueOf(award.coins()), challenge.title()));
		// Si la cuenta ya estaba en el máximo, economy no acredita: el intento dice lo que se pagó.
		int coins = receipt.coinEntryId() == null ? 0 : award.coins();
		// Uno de recuperación aprobado devuelve una vida, cortada en el máximo; desaprobado, nada. Cada uno aprobado
		// devuelve la suya: el intento se cierra una sola vez, con el intento bloqueado.
		boolean lifeRecovered = attempt.isRecovery() && passed && stakes.recoverLife(
				new LifeRecovery(attempt.cohortId(), attempt.studentId(), attempt.id())).recovered();
		attempt.grade(score, passed, coins, award.xp(), receipt.lifeLost(), lifeRecovered, by, now);
		attempts.saveAndFlush(attempt);

		ChallengeResultStatus previous = result.status();
		settle(result, settings, passed, now);
		UUID organization = TenantScope.current().orElseThrow();
		events.publishEvent(new AttemptGraded(organization, attempt.cohortId(), attempt.challengeId(), attempt.id(),
				attempt.studentId(), attempt.number(), challenge.kind(), attempt.score(), passed, by, coins, award.xp(),
				receipt.lifeLost(), attempt.kind(), lifeRecovered, now));
		if (previous != result.status()) {
			events.publishEvent(new ChallengeResultChanged(organization, attempt.cohortId(), attempt.challengeId(),
					attempt.studentId(), previous, result.status(), result.countedScore(), now));
		}
	}

	/** El resultado se recalcula con todos los intentos corregidos del alumno en el desafío. */
	private void settle(Result result, ChallengeSettings settings, boolean passedNow, Instant now) {
		List<CountedAttempt.Graded> graded = attempts
				.findByChallengeIdAndStudentIdAndStatus(result.challengeId(), result.studentId(), AttemptStatus.GRADED)
				.stream()
				.map(a -> new CountedAttempt.Graded(a.id(), a.number(), a.score(), Boolean.TRUE.equals(a.passed())))
				.toList();
		boolean passedAny = graded.stream().anyMatch(CountedAttempt.Graded::passed);
		ChallengeResultStatus status = ResultStatus.of(passedAny, graded.size(), settings.retries());
		CountedAttempt.Graded counted = settings.countedAttempt().select(graded).orElse(null);
		result.settle(status, counted == null ? null : counted.id(), counted == null ? null : counted.score(), passedNow,
				now);
	}
}
