package com.aulaquest.chat.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.chat.domain.Block;

/** Los bloqueos de la organización del hilo. */
public interface Blocks {

	/** Guarda ya: un bloqueo repetido choca contra el único en este momento y no al confirmar. */
	Block saveAndFlush(Block block);

	Optional<Block> findByBlockerIdAndBlockedId(UUID blockerId, UUID blockedId);

	/** Los de esa cuenta, el más nuevo primero. */
	List<Block> findByBlockerIdOrderByCreatedAtDescIdDesc(UUID blockerId);

	int countByBlockerId(UUID blockerId);

	void delete(Block block);
}
