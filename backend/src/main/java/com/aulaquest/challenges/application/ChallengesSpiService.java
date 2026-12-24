package com.aulaquest.challenges.application;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import com.aulaquest.challenges.domain.Challenge;
import com.aulaquest.challenges.domain.port.Attempts;
import com.aulaquest.challenges.domain.port.Challenges;
import com.aulaquest.challenges.domain.port.Results;
import com.aulaquest.challenges.spi.AttemptStatus;
import com.aulaquest.challenges.spi.ChallengeDirectory;
import com.aulaquest.challenges.spi.ChallengeResults;
import com.aulaquest.challenges.spi.ChallengeSummary;
import com.aulaquest.challenges.spi.StudentChallengeResult;
import com.aulaquest.courses.spi.CohortArchiveCondition;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lo que {@code challenges} ofrece a otros módulos sobre los desafíos ({@code challenges.spi}) y la
 * condición de archivo que le pone a {@code courses}: una cohorte con intentos abiertos no se archiva
 * (spec, criterio 23).
 */
@Service
public class ChallengesSpiService implements ChallengeDirectory, ChallengeResults, CohortArchiveCondition {

	static final String OPEN_CHALLENGE_ATTEMPTS = "OPEN_CHALLENGE_ATTEMPTS";

	private final Challenges challenges;
	private final Attempts attempts;
	private final Results results;

	public ChallengesSpiService(Challenges challenges, Attempts attempts, Results results) {
		this.challenges = challenges;
		this.attempts = attempts;
		this.results = results;
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<ChallengeSummary> find(UUID challengeId) {
		requireTenant();
		return challenges.findById(challengeId).map(ChallengesSpiService::summary);
	}

	@Override
	@Transactional(readOnly = true)
	public List<ChallengeSummary> inCohort(UUID cohortId) {
		requireTenant();
		return challenges.findByCohortIdOrderByCreatedAtAscIdAsc(cohortId).stream().map(ChallengesSpiService::summary)
				.toList();
	}

	/**
	 * Un resultado por desafío en que el alumno abrió algún intento (el resultado nace con el primero), con la XP
	 * sumada de sus intentos. Dos consultas en la misma transacción de solo lectura.
	 */
	@Override
	@Transactional(readOnly = true)
	public List<StudentChallengeResult> ofStudent(UUID cohortId, UUID studentId) {
		requireTenant();
		Map<UUID, Long> xp = attempts.xpByChallenge(cohortId, studentId).stream()
				.collect(Collectors.toMap(Attempts.XpByChallenge::getChallengeId, Attempts.XpByChallenge::getXp));
		return results.findByCohortIdAndStudentId(cohortId, studentId).stream()
				.map(result -> new StudentChallengeResult(result.challengeId(), result.status(),
						Math.toIntExact(xp.getOrDefault(result.challengeId(), 0L))))
				.toList();
	}

	@Override
	@Transactional(readOnly = true)
	public int gradedAttempts(UUID cohortId, UUID studentId) {
		requireTenant();
		return attempts.countByCohortIdAndStudentIdAndStatusAndAnnulledAtIsNull(cohortId, studentId,
				AttemptStatus.GRADED);
	}

	/**
	 * {@code courses} la pide con la cohorte bloqueada para escribir. Abrir un intento bloquea la cohorte
	 * para compartir antes de crearlo ({@code CohortMemberships.confirmStudying}): o el archivo espera y
	 * acá ve el intento, o la apertura espera y encuentra la cohorte archivada.
	 */
	@Override
	@Transactional(readOnly = true)
	public Optional<String> blockingReason(UUID cohortId) {
		requireTenant();
		return attempts.countByCohortIdAndStatus(cohortId, AttemptStatus.OPEN) > 0
				? Optional.of(OPEN_CHALLENGE_ATTEMPTS) : Optional.empty();
	}

	private static ChallengeSummary summary(Challenge challenge) {
		return new ChallengeSummary(challenge.id(), challenge.cohortId(), challenge.kind(), challenge.status(),
				challenge.title(), challenge.settings().mandatory(), challenge.settings().dueAt());
	}

	static void requireTenant() {
		if (TenantScope.current().isEmpty()) {
			throw new IllegalStateException("challenges.spi se usa con una organización en el hilo");
		}
	}
}
