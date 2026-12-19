package com.aulaquest.economy.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.economy.domain.CoinGrant;

/** Los ajustes manuales de la organización del hilo. */
public interface CoinGrants {

	/** Guarda ya: dos pedidos a la vez con el mismo id chocan acá. */
	CoinGrant saveAndFlush(CoinGrant grant);

	Optional<CoinGrant> findById(UUID id);
}
