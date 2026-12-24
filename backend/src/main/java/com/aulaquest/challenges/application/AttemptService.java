package com.aulaquest.challenges.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.challenges.domain.Attempt;
import com.aulaquest.challenges.domain.Challenge;
import com.aulaquest.challenges.domain.ChallengeVersion;
import com.aulaquest.challenges.domain.ChallengesAccess;
import com.aulaquest.challenges.domain.Result;
import com.aulaquest.challenges.domain.port.Attempts;
import com.aulaquest.challenges.domain.port.ChallengeVersions;
import com.aulaquest.challenges.domain.port.Challenges;
import com.aulaquest.challenges.domain.port.Results;
import com.aulaquest.challenges.domain.port.RowLocks;
import com.aulaquest.challenges.domain.rules.AttemptBudget;
import com.aulaquest.challenges.domain.rules.AttemptExpiry;
import com.aulaquest.challenges.domain.rules.ChallengeSettings;
import com.aulaquest.challenges.domain.rules.GradeNotice;
import com.aulaquest.challenges.domain.rules.Rewards;
import com.aulaquest.challenges.spi.AttemptKind;
import com.aulaquest.challenges.spi.AttemptOpeningCondition;
import com.aulaquest.challenges.spi.AttemptStatus;
import com.aulaquest.challenges.spi.ChallengeContent;
import com.aulaquest.challenges.spi.ChallengeKind;
import com.aulaquest.challenges.spi.ChallengeResultStatus;
import com.aulaquest.challenges.spi.ChallengeStatus;
import com.aulaquest.challenges.spi.ClosedBy;
import com.aulaquest.challenges.spi.OpeningDecision;
import com.aulaquest.challenges.spi.OpeningRequest;
import com.aulaquest.challenges.spi.event.ChallengeResultChanged;
import com.aulaquest.courses.spi.CohortDirectory;
import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.courses.spi.CohortSummary;
import com.aulaquest.economy.spi.ChallengeStakes;
import com.aulaquest.economy.spi.LifeStake;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Abrir, retomar, entregar y ver intentos. Todo lo que hace un alumno en un desafío pasa con la fila de
 * su resultado bloqueada ({@code challenges_result}); después el intento, la cohorte para compartir, lo
 * que bloquee el contenido y al final la cuenta de {@code economy} ({@link RowLocks}). Las condiciones de apertura
 * de otros módulos ({@link AttemptOpeningCondition}) se preguntan antes de crear el intento y no bloquean nada.
 *
 * <p>Un intento abierto con la hora pasada se cierra en el primer acceso del alumno, en su propia
 * transacción, antes de lo que haya pedido: si después abrir falla (el desafío venció, no le quedan
 * vidas), el cierre queda hecho. Si el contenido todavía no tiene la nota, ese intento no se cierra: queda
 * abierto, en corrección, y abrir devuelve ese mismo.
 */
@Service
public class AttemptService {

	private final Challenges challenges;
	private final ChallengeVersions versions;
	private final Attempts attempts;
	private final Results results;
	private final RowLocks locks;
	private final ChallengesGuard guard;
	private final CohortDirectory cohorts;
	private final CohortMemberships memberships;
	private final ChallengeContents contents;
	private final RewardParameters parameters;
	private final ChallengeStakes stakes;
	private final AttemptCloser closer;
	private final ObjectProvider<AttemptOpeningCondition> conditions;
	private final ApplicationEventPublisher events;
	private final TransactionTemplate transaction;
	private final TransactionTemplate readOnly;
	private final Clock clock;

	public AttemptService(Challenges challenges, ChallengeVersions versions, Attempts attempts, Results results,
			RowLocks locks, ChallengesGuard guard, CohortDirectory cohorts, CohortMemberships memberships,
			ChallengeContents contents, RewardParameters parameters, ChallengeStakes stakes, AttemptCloser closer,
			ObjectProvider<AttemptOpeningCondition> conditions, ApplicationEventPublisher events,
			PlatformTransactionManager transactions, Clock clock) {
		this.challenges = challenges;
		this.versions = versions;
		this.attempts = attempts;
		this.results = results;
		this.locks = locks;
		this.guard = guard;
		this.cohorts = cohorts;
		this.memberships = memberships;
		this.contents = contents;
		this.parameters = parameters;
		this.stakes = stakes;
		this.closer = closer;
		this.conditions = conditions;
		this.events = events;
		this.transaction = new TransactionTemplate(transactions);
		this.readOnly = new TransactionTemplate(transactions);
		this.readOnly.setReadOnly(true);
		this.clock = clock;
	}

	/**
	 * Abre el intento siguiente, o devuelve el que está abierto. Dos primeras aperturas a la vez chocan
	 * contra el único del resultado: la que pierde vuelve a empezar una vez, encuentra el resultado y
	 * espera su bloqueo.
	 */
	public OpenedAttempt open(AuthenticatedUser user, UUID challengeId) {
		closeIfExpired(challengeId, user.accountId());
		try {
			return transaction.execute(status -> openLocked(user, challengeId));
		} catch (DataIntegrityViolationException createdByAnother) {
			return transaction.execute(status -> openLocked(user, challengeId));
		}
	}

	/** Entrega su intento. Uno ya cerrado se devuelve como quedó: entregar dos veces no corrige dos veces. */
	public AttemptDetails submit(AuthenticatedUser user, UUID attemptId) {
		return transaction.execute(status -> {
			Attempt found = attempts.findById(attemptId).filter(a -> a.studentId().equals(user.accountId()))
					.orElseThrow(AttemptService::notFound);
			Result result = locks.lockResult(found.challengeId(), found.studentId()).orElseThrow();
			Attempt attempt = locks.lockAttempt(attemptId).orElseThrow();
			Instant now = now();
			closer.close(result, attempt, attempt.isExpiredAt(now) ? ClosedBy.EXPIRY : ClosedBy.STUDENT, now);
			return AttemptDetails.of(attempt);
		});
	}

	/** Los suyos en el desafío, el más nuevo primero. Sigue viéndolos aunque ya no curse. */
	public List<AttemptDetails> mine(AuthenticatedUser user, UUID challengeId) {
		requireChallenge(challengeId);
		closeIfExpired(challengeId, user.accountId());
		return readOnly.execute(status -> attempts
				.findByChallengeIdAndStudentIdOrderByNumberDesc(challengeId, user.accountId()).stream()
				.map(AttemptDetails::of).toList());
	}

	/** El dueño ve el suyo (y, si venció, lo cierra); el personal con papel, los de su cohorte. */
	public AttemptDetails get(AuthenticatedUser user, UUID attemptId) {
		Attempt attempt = readOnly.execute(status -> attempts.findById(attemptId)).orElseThrow(AttemptService::notFound);
		if (attempt.studentId().equals(user.accountId()) && ChallengesAccess.canSeeOwn(user.permissions())) {
			closeIfExpired(attempt.challengeId(), attempt.studentId());
			return readOnly.execute(status -> AttemptDetails.of(attempts.findById(attemptId).orElseThrow()));
		}
		if (!readOnly.execute(status -> guard.of(attempt.cohortId(), user).access().canSeeResults())) {
			throw notFound();
		}
		ChallengeKind kind = readOnly.execute(status -> challenges.findById(attempt.challengeId())
				.orElseThrow(ChallengeService::notFound).kind());
		return AttemptDetails.of(attempt, GradeNotice.of(kind, attempt.score(), true, attempt.gradedByTeacher()));
	}

	private OpenedAttempt openLocked(AuthenticatedUser user, UUID challengeId) {
		UUID studentId = user.accountId();
		Challenge challenge = locks.shareChallenge(challengeId).orElseThrow(ChallengeService::notFound);
		ChallengesGuard.Guarded guarded = guard.of(challenge.cohortId(), user);
		if (!guarded.access().canAttempt()) {
			throw ChallengesGuard.forbidden();
		}
		Optional<Result> locked = locks.lockResult(challengeId, studentId);
		boolean fresh = locked.isEmpty();
		// El primero lo inserta, y el INSERT también espera: el único, si otro lo está creando.
		Result result = locked.orElseGet(() -> results.saveAndFlush(
				new Result(challengeId, challenge.cohortId(), studentId, now())));
		Optional<Attempt> open = attempts.findFirstByChallengeIdAndStudentIdAndStatus(challengeId, studentId,
				AttemptStatus.OPEN).flatMap(a -> locks.lockAttempt(a.id()));
		// La hora, después de los bloqueos: si la apertura esperó la fila mientras vencía el desafío, no abre.
		Instant now = now();

		if (open.isPresent() && open.get().isOpen()) {
			if (open.get().isExpiredAt(now)) {
				closer.close(result, open.get(), ClosedBy.EXPIRY, now);
			}
			// Sigue abierto si está en hora, o si venció recién y el contenido todavía no tiene la nota (en
			// corrección): es el que se devuelve, y no se crea otro.
			if (open.get().isOpen()) {
				return new OpenedAttempt(AttemptDetails.of(open.get()), false);
			}
		}

		requireOpenForAttempts(challenge, guarded.cohort(), now);
		if (!memberships.confirmStudying(challenge.cohortId(), studentId)) {
			boolean archived = cohorts.find(challenge.cohortId()).map(c -> c.status() == CohortStatus.ARCHIVED)
					.orElse(true);
			throw archived ? notOpen("La cohorte está archivada.") : ChallengesGuard.forbidden();
		}
		// Confirmar que cursa bloquea la cohorte para compartir y también espera: el intento se abre con la hora
		// de después, y si el desafío venció mientras tanto, no se abre.
		Instant openedAt = now();
		requireBeforeDue(challenge, openedAt);
		// Con el resultado bloqueado y antes de crear el intento y de reservar la vida: si una niega, no queda nada.
		// Retomar el abierto volvió arriba y no pregunta.
		AttemptKind kind = requireConditions(new OpeningRequest(challengeId, challenge.cohortId(), studentId, openedAt));
		boolean recovery = kind == AttemptKind.RECOVERY;

		ChallengeVersion version = versions.findFirstByChallengeIdOrderByNumberDesc(challengeId).orElseThrow();
		ChallengeSettings settings = version.settings();
		int number = attempts.maxNumber(challengeId, studentId) + 1;
		// Uno de recuperación no pone vida, no paga ni da XP; los de recuperación no cuentan para los gratis ni como
		// "ya aprobó" de los demás (spec de roadmap, "Recuperación").
		int normalNumber = attempts.countByChallengeIdAndStudentIdAndKindAndAnnulledAtIsNull(challengeId, studentId,
				AttemptKind.NORMAL) + 1;
		boolean alreadyPassed = !recovery && attempts.existsByChallengeIdAndStudentIdAndKindAndPassedTrueAndAnnulledAtIsNull(challengeId,
				studentId, AttemptKind.NORMAL);
		boolean lifeAtStake = !recovery && AttemptBudget.lifeAtStake(normalNumber, settings.retries(), alreadyPassed);
		int coins = recovery ? 0 : Rewards.coins(settings.coins(), settings.mandatory(), parameters.challengeCoins());
		int xpMax = recovery ? 0 : Rewards.xpMax(settings.xp(), settings.difficulty(), parameters.difficultyXp());
		Instant expiresAt = AttemptExpiry.expiresAt(openedAt, settings.timeLimitMinutes(), settings.dueAt());
		Attempt attempt = attempts.saveAndFlush(new Attempt(challengeId, version.id(), challenge.cohortId(), studentId,
				number, kind, lifeAtStake, openedAt, expiresAt, coins, xpMax, alreadyPassed));

		ChallengeContent content = contents.forKind(challenge.kind()).orElseThrow(
				() -> new IllegalStateException("Sin contenido para un desafío publicado de tipo " + challenge.kind()));
		content.prepare(AttemptsSpiService.open(attempt));
		if (lifeAtStake) {
			stakes.stakeLife(new LifeStake(challenge.cohortId(), studentId, attempt.id()));
		}
		// Los usados: con un anulado, menos que el número del que se abre.
		result.opened(attempts.countByChallengeIdAndStudentIdAndAnnulledAtIsNull(challengeId, studentId), openedAt);
		if (fresh) {
			events.publishEvent(new ChallengeResultChanged(TenantScope.current().orElseThrow(), challenge.cohortId(),
					challengeId, studentId, null, ChallengeResultStatus.IN_PROGRESS, null, openedAt));
		}
		return new OpenedAttempt(AttemptDetails.of(attempt), true);
	}

	/**
	 * Pregunta a las condiciones de apertura, en el orden de Spring; la primera que niega corta con 409
	 * {@code challenge-locked} y su motivo. Si alguna dice {@code RECOVERY}, el intento es de recuperación.
	 */
	private AttemptKind requireConditions(OpeningRequest request) {
		AttemptKind kind = AttemptKind.NORMAL;
		for (AttemptOpeningCondition condition : conditions.orderedStream().toList()) {
			OpeningDecision decision = condition.check(request);
			if (!decision.allowed()) {
				throw new ProblemException(ProblemType.CHALLENGE_LOCKED,
						"El desafío todavía no se puede intentar: " + decision.reason() + ".",
						Map.of("reason", decision.reason()));
			}
			if (decision.kind() == AttemptKind.RECOVERY) {
				kind = AttemptKind.RECOVERY;
			}
		}
		return kind;
	}

	/**
	 * Si el alumno tiene un intento abierto con la hora pasada, lo cierra en su propia transacción. La primera
	 * lectura solo evita la transacción; lo que cierra se decide con la hora de después de los bloqueos.
	 */
	private void closeIfExpired(UUID challengeId, UUID studentId) {
		Instant seen = now();
		boolean expired = readOnly.execute(status -> attempts
				.findFirstByChallengeIdAndStudentIdAndStatus(challengeId, studentId, AttemptStatus.OPEN)
				.map(a -> a.isExpiredAt(seen)).orElse(false));
		if (!expired) {
			return;
		}
		transaction.executeWithoutResult(status -> locks.lockResult(challengeId, studentId).ifPresent(result ->
				attempts.findFirstByChallengeIdAndStudentIdAndStatus(challengeId, studentId, AttemptStatus.OPEN)
						.flatMap(a -> locks.lockAttempt(a.id()))
						.ifPresent(a -> {
							Instant now = now();
							if (a.isExpiredAt(now)) {
								closer.close(result, a, ClosedBy.EXPIRY, now);
							}
						})));
	}

	/** En microsegundos, como lo guarda PostgreSQL. */
	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}

	private void requireChallenge(UUID challengeId) {
		if (readOnly.execute(status -> challenges.findById(challengeId)).isEmpty()) {
			throw ChallengeService.notFound();
		}
	}

	/** Publicado, de una cohorte activa y sin vencer. */
	private static void requireOpenForAttempts(Challenge challenge, CohortSummary cohort, Instant now) {
		if (challenge.status() != ChallengeStatus.PUBLISHED) {
			throw notOpen("El desafío no está publicado.");
		}
		if (cohort.status() != CohortStatus.ACTIVE) {
			throw notOpen("La cohorte no está activa.");
		}
		requireBeforeDue(challenge, now);
	}

	private static void requireBeforeDue(Challenge challenge, Instant now) {
		Instant dueAt = challenge.settings().dueAt();
		if (dueAt != null && !now.isBefore(dueAt)) {
			throw notOpen("El desafío ya venció.");
		}
	}

	private static ProblemException notOpen(String detail) {
		return new ProblemException(ProblemType.CHALLENGE_NOT_OPEN, detail);
	}

	static ProblemException notFound() {
		return new ProblemException(ProblemType.NOT_FOUND, "No existe ese intento.");
	}
}
