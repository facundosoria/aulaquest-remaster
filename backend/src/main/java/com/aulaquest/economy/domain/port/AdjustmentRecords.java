package com.aulaquest.economy.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.economy.domain.AdjustmentRecord;

/** Los ajustes de liquidaciones de la organización del hilo. Se leen y se guardan con la cuenta bloqueada. */
public interface AdjustmentRecords {

	AdjustmentRecord saveAndFlush(AdjustmentRecord record);

	Optional<AdjustmentRecord> findByRevisionId(UUID revisionId);

	List<AdjustmentRecord> findByAttemptId(UUID attemptId);
}
