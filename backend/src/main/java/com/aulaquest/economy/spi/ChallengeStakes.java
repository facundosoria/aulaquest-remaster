package com.aulaquest.economy.spi;

import java.util.UUID;

/**
 * Las vidas en juego, el premio y la vida recuperada de un desafío, para {@code challenges}. Corre en la
 * transacción de quien llama ({@code Propagation.MANDATORY}), como {@link EconomyLedger}. Solo escribe asientos
 * {@code CHALLENGE_CREDIT} y {@code CHALLENGE_DEBIT}, y {@code RECOVERY_CREDIT} solo desde {@link #recoverLife}.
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

	/**
	 * Devuelve una vida por un intento de recuperación aprobado. Asegura y bloquea la cuenta; con la cuenta abierta y
	 * menos vidas que el máximo de {@code PAR-12}, escribe un {@code RECOVERY_CREDIT} de +1 con el intento de
	 * referencia y publica {@code LivesMoved}; en el máximo no escribe nada y devuelve {@code recovered = false} (no es
	 * un error). El mismo intento otra vez devuelve el asiento que hay con {@code repeated}. Lanza
	 * {@code ProblemException} {@code account-closed} y {@code not-found} como {@link EconomyLedger#charge}.
	 *
	 * <p>En el máximo no queda constancia: si se llamara otra vez con el mismo intento después de que el alumno perdiera
	 * una vida, sumaría. No pasa porque {@code challenges} cierra un intento una sola vez, con el intento bloqueado.
	 */
	RecoveryReceipt recoverLife(LifeRecovery recovery);
}
