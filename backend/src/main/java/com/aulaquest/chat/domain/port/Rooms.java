package com.aulaquest.chat.domain.port;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.chat.domain.Room;

/** Las salas de la organización del hilo. */
public interface Rooms {

	/** Guarda ya: una sala nueva choca contra el único de su cohorte o de su par en este momento y no al confirmar. */
	Room saveAndFlush(Room room);

	Optional<Room> findById(UUID id);

	/** La sala de la cohorte, si ya la pidió alguien. */
	Optional<Room> findByCohortId(UUID cohortId);

	/** Las salas de esas cohortes (las que ya se pidieron). */
	List<Room> findByCohortIdIn(Collection<UUID> cohortIds);

	/** Los directos de la cuenta, en los que es una de las dos. */
	List<Room> findDirectsOf(UUID accountId);

	/** El directo del par (el menor id primero, como {@code PairKey}). */
	Optional<Room> findByAccountLowAndAccountHigh(UUID low, UUID high);
}
