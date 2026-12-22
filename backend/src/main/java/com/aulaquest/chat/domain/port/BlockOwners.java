package com.aulaquest.chat.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.chat.domain.BlockOwner;

/** Las cuentas que bloquean, de la organización del hilo. */
public interface BlockOwners {

	Optional<BlockOwner> findById(UUID accountId);

	/** Guarda ya: una segunda creación de la misma cuenta choca contra la clave en este momento. */
	BlockOwner saveAndFlush(BlockOwner owner);
}
