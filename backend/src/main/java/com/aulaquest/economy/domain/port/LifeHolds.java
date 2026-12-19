package com.aulaquest.economy.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.economy.domain.HoldStatus;
import com.aulaquest.economy.domain.LifeHold;

/** Las vidas en juego de la organización del hilo. Se leen y cambian con la cuenta bloqueada. */
public interface LifeHolds {

	LifeHold saveAndFlush(LifeHold hold);

	Optional<LifeHold> findByAttemptId(UUID attemptId);

	List<LifeHold> findByAccountIdAndStatus(UUID accountId, HoldStatus status);
}
