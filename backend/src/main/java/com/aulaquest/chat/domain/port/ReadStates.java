package com.aulaquest.chat.domain.port;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.chat.domain.ReadState;

/** Las marcas de lectura de la organización del hilo. */
public interface ReadStates {

	/** Guarda ya: la primera marca de una cuenta en una sala choca contra la clave si otra la puso a la vez. */
	ReadState saveAndFlush(ReadState state);

	Optional<ReadState> findByRoomIdAndAccountId(UUID roomId, UUID accountId);

	/** Las marcas de esa cuenta en esas salas. */
	List<ReadState> findByAccountIdAndRoomIdIn(UUID accountId, Collection<UUID> roomIds);
}
