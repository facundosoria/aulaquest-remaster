package com.aulaquest.economy.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.economy.domain.Settlement;

/** Las liquidaciones de intentos de la organización del hilo. Se leen y se guardan con la cuenta bloqueada. */
public interface Settlements {

	Settlement saveAndFlush(Settlement settlement);

	Optional<Settlement> findByAttemptId(UUID attemptId);
}
