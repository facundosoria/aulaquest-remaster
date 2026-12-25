package com.aulaquest.challenges.application;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.challenges.domain.Attempt;
import com.aulaquest.challenges.domain.Challenge;
import com.aulaquest.challenges.domain.port.Attempts;
import com.aulaquest.challenges.domain.port.Challenges;
import com.aulaquest.challenges.domain.port.RowLocks;
import com.aulaquest.challenges.spi.AttemptDirectory;
import com.aulaquest.challenges.spi.AttemptLocks;
import com.aulaquest.challenges.spi.AttemptStatus;
import com.aulaquest.challenges.spi.AttemptView;
import com.aulaquest.challenges.spi.OpenAttempt;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.OpenAttempts;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static com.aulaquest.challenges.application.ChallengesSpiService.requireTenant;

/** Lo que {@code challenges} ofrece a otros módulos sobre los intentos: leerlos y bloquear uno abierto. */
@Service
public class AttemptsSpiService implements AttemptLocks, AttemptDirectory, OpenAttempts {

	/** Cada id es un parámetro de la consulta, y PostgreSQL no admite más de 65.535 en una. */
	private static final int IDS_PER_QUERY = 10_000;

	private final Challenges challenges;
	private final Attempts attempts;
	private final RowLocks locks;
	private final Clock clock;

	public AttemptsSpiService(Challenges challenges, Attempts attempts, RowLocks locks, Clock clock) {
		this.challenges = challenges;
		this.attempts = attempts;
		this.locks = locks;
		this.clock = clock;
	}

	/**
	 * Relee el intento después de bloquearlo: una entrega que terminó mientras esperaba ya lo dejó cerrado, o en
	 * corrección. En corrección tampoco se escribe, antes y después de su hora ({@code isExpiredAt} da falso para
	 * uno en corrección: por eso se pregunta aparte).
	 */
	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public OpenAttempt lockOpen(UUID attemptId, UUID studentId) {
		requireTenant();
		Attempt attempt = locks.lockAttempt(attemptId)
				.filter(found -> found.studentId().equals(studentId))
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No existe ese intento."));
		if (!attempt.isOpen() || attempt.isGradingPending() || attempt.isExpiredAt(clock.instant())) {
			throw new ProblemException(ProblemType.ATTEMPT_CLOSED, "El intento ya está cerrado.");
		}
		return open(attempt);
	}

	/** Para el freno de los términos: vencido o en corrección ya no cuenta como abierto. No cierra nada. */
	@Override
	@Transactional(readOnly = true)
	public boolean isOwnOpen(UUID accountId, UUID attemptId) {
		requireTenant();
		return attempts.findById(attemptId)
				.filter(attempt -> attempt.studentId().equals(accountId))
				.filter(attempt -> attempt.isOpen() && !attempt.isGradingPending() && !attempt.isExpiredAt(clock.instant()))
				.isPresent();
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<AttemptView> find(UUID attemptId) {
		requireTenant();
		return attempts.findById(attemptId).map(AttemptsSpiService::view);
	}

	@Override
	@Transactional(readOnly = true)
	public List<AttemptView> findAll(Collection<UUID> attemptIds) {
		requireTenant();
		List<UUID> ids = List.copyOf(attemptIds);
		List<AttemptView> found = new ArrayList<>();
		for (int from = 0; from < ids.size(); from += IDS_PER_QUERY) {
			attempts.findByIdIn(ids.subList(from, Math.min(from + IDS_PER_QUERY, ids.size())))
					.forEach(attempt -> found.add(view(attempt)));
		}
		return found;
	}

	@Override
	@Transactional(readOnly = true)
	public boolean correctionVisible(UUID attemptId) {
		requireTenant();
		Optional<Attempt> found = attempts.findById(attemptId);
		if (found.isEmpty() || !found.get().counts()) {
			return false;
		}
		Attempt attempt = found.get();
		Challenge challenge = challenges.findById(attempt.challengeId()).orElseThrow();
		Instant dueAt = challenge.settings().dueAt();
		return switch (challenge.settings().correctionRelease()) {
			case ON_PASS -> Boolean.TRUE.equals(attempt.passed());
			case AFTER_DUE_DATE -> dueAt != null && !clock.instant().isBefore(dueAt);
			case NEVER -> false;
		};
	}

	private static AttemptView view(Attempt attempt) {
		return new AttemptView(attempt.id(), attempt.challengeId(), attempt.cohortId(), attempt.studentId(),
				attempt.status(), attempt.closedAt(), attempt.isAnnulled() ? Boolean.FALSE : attempt.passed(),
				attempt.isGradingPending());
	}

	static OpenAttempt open(Attempt attempt) {
		return new OpenAttempt(attempt.id(), attempt.challengeId(), attempt.cohortId(), attempt.studentId(),
				attempt.number(), attempt.expiresAt());
	}
}
