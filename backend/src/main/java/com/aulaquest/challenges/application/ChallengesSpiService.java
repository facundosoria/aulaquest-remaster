package com.aulaquest.challenges.application;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.challenges.domain.port.Attempts;
import com.aulaquest.challenges.domain.port.Challenges;
import com.aulaquest.challenges.spi.AttemptStatus;
import com.aulaquest.challenges.spi.ChallengeDirectory;
import com.aulaquest.challenges.spi.ChallengeSummary;
import com.aulaquest.courses.spi.CohortArchiveCondition;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lo que {@code challenges} ofrece a otros módulos sobre los desafíos ({@code challenges.spi}) y la
 * condición de archivo que le pone a {@code courses}: una cohorte con intentos abiertos no se archiva
 * (spec, criterio 22).
 */
@Service
public class ChallengesSpiService implements ChallengeDirectory, CohortArchiveCondition {

	static final String OPEN_CHALLENGE_ATTEMPTS = "OPEN_CHALLENGE_ATTEMPTS";

	private final Challenges challenges;
	private final Attempts attempts;

	public ChallengesSpiService(Challenges challenges, Attempts attempts) {
		this.challenges = challenges;
		this.attempts = attempts;
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<ChallengeSummary> find(UUID challengeId) {
		requireTenant();
		return challenges.findById(challengeId).map(challenge -> new ChallengeSummary(challenge.id(),
				challenge.cohortId(), challenge.kind(), challenge.status(), challenge.title(),
				challenge.settings().mandatory(), challenge.settings().dueAt()));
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

	static void requireTenant() {
		if (TenantScope.current().isEmpty()) {
			throw new IllegalStateException("challenges.spi se usa con una organización en el hilo");
		}
	}
}
