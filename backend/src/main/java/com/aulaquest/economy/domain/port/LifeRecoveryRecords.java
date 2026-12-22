package com.aulaquest.economy.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.economy.domain.LifeRecoveryRecord;

/** Las constancias de recuperación de la organización del hilo. Se leen y se guardan con la cuenta bloqueada. */
public interface LifeRecoveryRecords {

	LifeRecoveryRecord saveAndFlush(LifeRecoveryRecord record);

	Optional<LifeRecoveryRecord> findByAttemptId(UUID attemptId);
}
