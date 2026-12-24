package com.aulaquest.practical.domain.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.practical.domain.ReferenceRun;
import com.aulaquest.practical.domain.ReferenceRunPurpose;
import com.aulaquest.practical.domain.ReferenceRunStatus;

/**
 * Las pruebas de la solución de la organización del hilo. Lo que se lee acá sin bloqueo sirve para consultar o para
 * saber cuáles mirar; una escritura se decide con la prueba bloqueada ({@link RowLocks}).
 */
public interface ReferenceRuns {

	ReferenceRun saveAndFlush(ReferenceRun run);

	Optional<ReferenceRun> findById(UUID id);

	/** La que está en cola para el desafío: hay una como mucho. */
	default Optional<ReferenceRun> findQueued(UUID challengeId) {
		return findByChallengeIdAndStatus(challengeId, ReferenceRunStatus.QUEUED).stream().findFirst();
	}

	List<ReferenceRun> findByChallengeIdAndStatus(UUID challengeId, ReferenceRunStatus status);

	/** Las últimas 20 de un desafío, la más nueva primero. */
	List<ReferenceRun> findTop20ByChallengeIdOrderByCreatedAtDescIdDesc(UUID challengeId);

	/** La última de ese propósito para esa versión. */
	Optional<ReferenceRun> findFirstByChallengeIdAndPurposeAndMainShaAndTestsShaAndPlanHashOrderByCreatedAtDescIdDesc(
			UUID challengeId, ReferenceRunPurpose purpose, String mainSha, String testsSha, String planHash);

	/** Las de una versión en ese estado, las corridas hace menos primero; hasta 100. */
	List<ReferenceRun> findTop100ByChallengeIdAndStatusAndMainShaAndTestsShaAndPlanHashOrderByRunStartedAtDescIdDesc(
			UUID challengeId, ReferenceRunStatus status, String mainSha, String testsSha, String planHash);

	/** En ese estado, las más viejas primero; hasta 100: para el barrido. */
	List<ReferenceRun> findTop100ByStatusOrderByCreatedAtAscIdAsc(ReferenceRunStatus status);

	/** Las que pidió una persona para el desafío después de esa hora: el cupo por hora. */
	long countByChallengeIdAndRequestedByIsNotNullAndCreatedAtAfter(UUID challengeId, Instant after);

	/** Las que pidió una persona y están en ese estado: el cupo de la organización. */
	long countByStatusAndRequestedByIsNotNull(ReferenceRunStatus status);
}
