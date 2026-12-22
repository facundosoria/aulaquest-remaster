package com.aulaquest.chat.domain.rules;

import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * La clave de un directo: el par de cuentas ordenado, el menor id primero. Dos pedidos del mismo par, en
 * cualquier orden, dan la misma clave (y la base tiene un único sobre ella). El orden es el de PostgreSQL para
 * {@code uuid} (los 16 bytes sin signo, de izquierda a derecha), que es el que usa el {@code CHECK (account_low <
 * account_high)} de {@code chat_room}; {@link UUID#compareTo} compara con signo y daría otro orden.
 */
public record PairKey(UUID low, UUID high) {

	public PairKey {
		if (low.equals(high) || compare(low, high) > 0) {
			throw new IllegalArgumentException("El par tiene que ir ordenado y con dos cuentas distintas.");
		}
	}

	/** El par ordenado; la misma cuenta dos veces es 400 (nadie se escribe a sí mismo). */
	public static PairKey of(UUID first, UUID second) {
		if (first == null || second == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Falta la otra cuenta.");
		}
		if (first.equals(second)) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "No se puede abrir un directo con uno mismo.");
		}
		return compare(first, second) < 0 ? new PairKey(first, second) : new PairKey(second, first);
	}

	/** Si la cuenta es una de las dos. */
	public boolean includes(UUID account) {
		return low.equals(account) || high.equals(account);
	}

	/** La otra cuenta del par, o {@code null} si {@code account} no es ninguna de las dos. */
	public UUID otherThan(UUID account) {
		if (low.equals(account)) {
			return high;
		}
		return high.equals(account) ? low : null;
	}

	/** Como PostgreSQL ordena un {@code uuid}: sin signo, primero los 8 bytes de arriba. */
	static int compare(UUID a, UUID b) {
		int most = Long.compareUnsigned(a.getMostSignificantBits(), b.getMostSignificantBits());
		return most != 0 ? most : Long.compareUnsigned(a.getLeastSignificantBits(), b.getLeastSignificantBits());
	}
}
