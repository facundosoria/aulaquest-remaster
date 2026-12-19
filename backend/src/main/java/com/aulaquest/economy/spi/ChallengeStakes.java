package com.aulaquest.economy.spi;

import java.util.UUID;

/**
 * Las vidas en juego y el premio de un desafío, para {@code challenges}. Corre en la transacción de
 * quien llama ({@code Propagation.MANDATORY}), como {@link EconomyLedger}. Solo escribe asientos
 * {@code CHALLENGE_CREDIT} y {@code CHALLENGE_DEBIT}.
 *
 * @see com.aulaquest.economy.spi
 */
public interface ChallengeStakes {

	/**
	 * Pone una vida en juego en el intento, sin asiento: las vidas no cambian, las disponibles bajan
	 * una. Asegura la cuenta como {@link EconomyLedger}. La misma reserva otra vez devuelve la que hay.
	 * Lanza {@code ProblemException} {@code no-lives-left} sin vidas disponibles, {@code account-closed}
	 * y {@code not-found} como {@link EconomyLedger#charge}.
	 */
	StakeReceipt stakeLife(LifeStake stake);

	/**
	 * Cierra el intento, una sola vez: otra vez devuelve lo mismo con {@code repeated}. Aprobado: libera
	 * la reserva y acredita el premio, cortado en el saldo máximo. Desaprobado: con reserva, pierde la
	 * vida ({@code CHALLENGE_DEBIT} de -1); sin reserva, nada. {@code account-closed} si la cuenta se
	 * cerró. Desaprobado con monedas lanza {@code IllegalArgumentException}.
	 */
	SettlementReceipt settle(ChallengeSettlement settlement);

	/**
	 * Libera la reserva de un intento cancelado, sin asiento, aunque la cuenta esté cerrada. Sin reserva
	 * pendiente, {@code released = false}.
	 */
	ReleaseReceipt releaseLife(UUID cohortId, UUID studentId, UUID attemptId);
}
