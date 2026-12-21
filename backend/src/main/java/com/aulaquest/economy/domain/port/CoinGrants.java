package com.aulaquest.economy.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.economy.domain.CoinGrant;

/** Los ajustes manuales de la organización del hilo. */
public interface CoinGrants {

	/** Guarda ya; uno nuevo siempre se inserta: dos pedidos con el mismo id chocan acá, aunque el otro ya confirmó. */
	CoinGrant saveAndFlush(CoinGrant grant);

	Optional<CoinGrant> findById(UUID id);
}
