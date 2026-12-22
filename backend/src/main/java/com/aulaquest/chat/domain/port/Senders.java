package com.aulaquest.chat.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.chat.domain.Sender;

/** Las cuentas que mandan mensajes, de la organización del hilo. */
public interface Senders {

	Optional<Sender> findById(UUID accountId);

	/** Guarda ya: una segunda creación de la misma cuenta choca contra la clave en este momento. */
	Sender saveAndFlush(Sender sender);
}
