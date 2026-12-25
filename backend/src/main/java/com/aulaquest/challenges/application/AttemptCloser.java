package com.aulaquest.challenges.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.challenges.domain.Attempt;
import com.aulaquest.challenges.domain.Challenge;
import com.aulaquest.challenges.domain.Result;
import com.aulaquest.challenges.domain.port.Attempts;
import com.aulaquest.challenges.domain.port.ChallengeVersions;
import com.aulaquest.challenges.domain.port.Challenges;
import com.aulaquest.challenges.domain.rules.ChallengeSettings;
import com.aulaquest.challenges.domain.rules.CountedAttempt;
import com.aulaquest.challenges.domain.rules.PrizeDue;
import com.aulaquest.challenges.domain.rules.ResultStatus;
import com.aulaquest.challenges.domain.rules.Rewards;
import com.aulaquest.challenges.domain.rules.Verdict;
import com.aulaquest.challenges.spi.AttemptKind;
import com.aulaquest.challenges.spi.AttemptStatus;
import com.aulaquest.challenges.spi.ChallengeContent;
import com.aulaquest.challenges.spi.ChallengeResultStatus;
import com.aulaquest.challenges.spi.ClosedBy;
import com.aulaquest.challenges.spi.GradingStart;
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
 * El único que cierra un intento: la entrega, la tarea de vencimiento, el primer acceso a un intento
 * vencido y el aviso del contenido de que la nota está ({@code AttemptCompletion}) pasan por acá. Recibe el
 * resultado y el intento ya bloqueados (en ese orden) y decide: si el alumno ya no cursa, cancelado y la vida
 * liberada; si no, la nota del contenido, el veredicto, el premio y la vida (según lo que valga en ese momento:
 * otro intento aprobado los anula), la liquidación con {@code economy} (lo último que se bloquea), la vida que devuelve uno de recuperación aprobado y el resultado del alumno.
 *
 * <p>Antes de pedir la nota le pregunta al contenido si ya la tiene ({@code startGrading}). Si contesta
 * {@code PENDING}, el intento no se cierra: queda abierto, en corrección, con la hora y quién lo iba a cerrar
 * anotados, y nada se liquida hasta que el contenido avise.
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

	/**
	 * La entrega o el vencimiento, con el intento abierto: un cerrado se devuelve como estaba, sin tocar nada.
	 *
	 * <p>Uno que ya está en corrección (el alumno entrega otra vez) vuelve a preguntar al contenido, siempre con el
	 * {@code closedBy} anotado y no con {@code by}: si sigue {@code PENDING} no cambia nada, y si la nota ya está
	 * se cierra acá.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	void close(Result result, Attempt attempt, ClosedBy by, Instant now) {
		if (!attempt.isOpen()) {
			return;
		}
		ClosedBy closing = attempt.isGradingPending() ? attempt.gradingRequestedBy() : by;
		if (cancelIfNotStudying(attempt, closing, now)) {
			return;
		}
		Challenge challenge = challenges.findById(attempt.challengeId()).orElseThrow();
		ChallengeContent content = content(challenge);
		GradingStart start = Objects.requireNonNull(content.startGrading(attempt.id(), closing),
				"startGrading no contestó para un desafío " + challenge.kind());
		if (start == GradingStart.PENDING) {
			if (!attempt.isGradingPending()) {
				attempt.requestGrading(closing, now);
				attempts.saveAndFlush(attempt);
			}
			return;
		}
		grade(result, attempt, challenge, content, closing, now);
	}

	/**
	 * El aviso del contenido de que la nota está: cierra un intento en corrección con el {@code closedBy} anotado,
	 * sin volver a llamar a {@code startGrading}. Un cerrado (corregido o cancelado) se deja como estaba: el
	 * segundo aviso, o el que llega después de una entrega que ya lo cerró, no liquida otra vez.
	 *
	 * @throws IllegalStateException si está abierto y nadie pidió su corrección
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	void complete(Result result, Attempt attempt, Instant now) {
		if (!attempt.isOpen()) {
			return;
		}
		if (!attempt.isGradingPending()) {
			throw new IllegalStateException("El intento " + attempt.id() + " no está en corrección");
		}
		ClosedBy closing = attempt.gradingRequestedBy();
		if (cancelIfNotStudying(attempt, closing, now)) {
			return;
		}
		Challenge challenge = challenges.findById(attempt.challengeId()).orElseThrow();
		grade(result, attempt, challenge, content(challenge), closing, now);
	}

	/** El alumno ya no cursa: cancelado, sin nota y con la vida liberada, esté o no en corrección. */
	private boolean cancelIfNotStudying(Attempt attempt, ClosedBy by, Instant now) {
		if (memberships.isValidatedStudent(attempt.cohortId(), attempt.studentId())) {
			return false;
		}
		attempt.cancel(by, now);
		if (attempt.lifeAtStake()) {
			stakes.releaseLife(attempt.cohortId(), attempt.studentId(), attempt.id());
		}
		attempts.saveAndFlush(attempt);
		return true;
	}

	private ChallengeContent content(Challenge challenge) {
		return contents.forKind(challenge.kind()).orElseThrow(
				() -> new IllegalStateException("Sin contenido para corregir un desafío " + challenge.kind()));
	}

	/** La nota del contenido, el veredicto, el premio, la liquidación y el resultado. */
	private void grade(Result result, Attempt attempt, Challenge challenge, ChallengeContent content, ClosedBy by,
			Instant now) {
		ChallengeSettings settings = versions.findById(attempt.versionId()).orElseThrow().settings();
		BigDecimal score = content.grade(attempt.id());
		boolean keptPass = RecoveryPass.gave(attempts, result);
		boolean passed = Verdict.passed(score, settings.approvalThreshold());
		// Con el resultado bloqueado: si otro intento normal tiene aprobado el desafío ahora, este no paga ni cuesta la
		// vida que puso en juego. Uno de recuperación no depende de los demás.
		boolean passedElsewhere = !attempt.isRecovery() && attempts.existsByChallengeIdAndStudentIdAndKindAndPassedTrueAndAnnulledAtIsNull(
				attempt.challengeId(), attempt.studentId(), AttemptKind.NORMAL);
		attempt.decideRewards(passedElsewhere);
		int due = PrizeDue.coins(passed, attempt.rewardCoins(),
				attempts.unrecoveredCoins(attempt.challengeId(), attempt.studentId(), attempt.id()), passedElsewhere);
		Rewards.Award award = Rewards.award(passed, passedElsewhere, due, attempt.rewardXpMax(), score);
		SettlementReceipt receipt = stakes.settle(new ChallengeSettlement(attempt.cohortId(), attempt.studentId(),
				attempt.id(), passed, BigDecimal.valueOf(award.coins()), challenge.title(), passedElsewhere));
		// Si la cuenta ya estaba en el máximo, economy no acredita: el intento dice lo que se pagó.
		int coins = receipt.coinEntryId() == null ? 0 : award.coins();
		// Uno de recuperación aprobado devuelve una vida, cortada en el máximo; desaprobado, nada. Cada uno aprobado
		// devuelve la suya: el intento se cierra una sola vez, con el intento bloqueado.
		boolean lifeRecovered = attempt.isRecovery() && passed && stakes.recoverLife(
				new LifeRecovery(attempt.cohortId(), attempt.studentId(), attempt.id())).recovered();
		// Se lee antes de cerrarlo, que borra el pedido de corrección.
		Instant studentActedAt = attempt.isGradingPending() ? attempt.gradingRequestedAt() : now;
		attempt.grade(score, passed, coins, award.xp(), receipt.lifeLost(), lifeRecovered, by, now);
		attempts.saveAndFlush(attempt);

		ChallengeResultStatus previous = result.status();
		settle(result, settings, keptPass, passed && !attempt.isRecovery(), now);
		UUID organization = TenantScope.current().orElseThrow();
		events.publishEvent(new AttemptGraded(organization, attempt.cohortId(), attempt.challengeId(), attempt.id(),
				attempt.studentId(), attempt.number(), challenge.kind(), attempt.score(), passed, by, coins, award.xp(),
				receipt.lifeLost(), attempt.kind(), lifeRecovered, now, studentActedAt));
		if (previous != result.status()) {
			events.publishEvent(new ChallengeResultChanged(organization, attempt.cohortId(), attempt.challengeId(),
					attempt.studentId(), previous, result.status(), result.countedScore(), now));
		}
	}

	/** El resultado se recalcula con los intentos corregidos del alumno en el desafío ({@link RecoveryPass}). */
	private void settle(Result result, ChallengeSettings settings, boolean keptPass, boolean passedNow, Instant now) {
		List<CountedAttempt.Graded> graded = RecoveryPass
				.counting(attempts.findByChallengeIdAndStudentIdAndStatusAndAnnulledAtIsNull(result.challengeId(),
						result.studentId(), AttemptStatus.GRADED), keptPass)
				.stream()
				.map(a -> new CountedAttempt.Graded(a.id(), a.number(), a.score(), Boolean.TRUE.equals(a.passed())))
				.toList();
		boolean passedAny = keptPass || graded.stream().anyMatch(CountedAttempt.Graded::passed);
		ChallengeResultStatus status = ResultStatus.of(passedAny, graded.size(), settings.retries());
		CountedAttempt.Graded counted = settings.countedAttempt().select(graded).orElse(null);
		result.settle(status, counted == null ? null : counted.id(), counted == null ? null : counted.score(), passedNow,
				now);
	}
}
