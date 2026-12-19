package com.aulaquest.challenges.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.challenges.domain.Attempt;
import com.aulaquest.challenges.domain.Challenge;
import com.aulaquest.challenges.domain.Result;
import com.aulaquest.challenges.domain.port.RowLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;

/**
 * Bloquea con la consulta del repositorio (que filtra por organización) y después relee la fila: si ya
 * estaba cargada en la transacción, Hibernate devuelve esa instancia con lo que tenía antes de esperar
 * el bloqueo, y {@code refresh} la pisa con lo que hay en la base. Como {@code economy.AccountLocking}.
 */
@Component
class ChallengeRowLocking implements RowLocks {

	private final ChallengeRepository challenges;
	private final ChallengeResultRepository results;
	private final ChallengeAttemptRepository attempts;
	private final EntityManager entityManager;

	ChallengeRowLocking(ChallengeRepository challenges, ChallengeResultRepository results,
			ChallengeAttemptRepository attempts, EntityManager entityManager) {
		this.challenges = challenges;
		this.results = results;
		this.attempts = attempts;
		this.entityManager = entityManager;
	}

	@Override
	public Optional<Challenge> lockChallenge(UUID challengeId) {
		return challenges.findForUpdateById(challengeId).map(this::reread);
	}

	@Override
	public Optional<Challenge> shareChallenge(UUID challengeId) {
		return challenges.findForShareById(challengeId).map(this::reread);
	}

	@Override
	public Optional<Result> lockResult(UUID challengeId, UUID studentId) {
		return results.findForUpdateByChallengeIdAndStudentId(challengeId, studentId).map(this::reread);
	}

	@Override
	public Optional<Attempt> lockAttempt(UUID attemptId) {
		return attempts.findForUpdateById(attemptId).map(this::reread);
	}

	private <T> T reread(T locked) {
		entityManager.refresh(locked);
		return locked;
	}
}
