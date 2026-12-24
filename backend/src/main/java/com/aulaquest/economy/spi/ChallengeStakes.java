package com.aulaquest.economy.spi;

import java.util.UUID;

/**
 * Las vidas en juego, el premio y la vida recuperada de un desafío, para {@code challenges}. Corre en la
 * transacción de quien llama ({@code Propagation.MANDATORY}), como {@link EconomyLedger}. Solo escribe asientos
 * {@code CHALLENGE_CREDIT} y {@code CHALLENGE_DEBIT}, {@code RECOVERY_CREDIT} solo desde {@link #recoverLife}, y
 * {@code CHALLENGE_ADJUST_CREDIT} y {@code CHALLENGE_ADJUST_DEBIT} (de monedas y de vidas) solo desde {@link #adjust}.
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
	 * vida ({@code CHALLENGE_DEBIT} de -1); sin reserva, nada; con {@code keepLife}, la libera sin perderla.
	 * {@code account-closed} si la cuenta se cerró. Desaprobado con monedas lanza {@code IllegalArgumentException}.
	 */
	SettlementReceipt settle(ChallengeSettlement settlement);

	/**
	 * Acomoda las monedas y la vida de un intento cuya nota cambió de veredicto. De monedas mueve lo que corresponde menos lo que el
	 * intento tiene pagado en el libro. Aprobado nunca saca, y el crédito se corta en el saldo máximo;
	 * desaprobado saca hasta donde alcance el saldo, que no queda negativo. Cada revisión deja constancia aunque
	 * no mueva nada: la misma con los mismos datos devuelve lo de la primera con {@code repeated}; con otros, es
	 * {@code conflict}. Asegura y reabre la cuenta como {@link #settle}; cerrada por retiro o archivo,
	 * {@code account-closed}. No mira si {@code courses} sigue diciendo que cursa una cuenta abierta: quien llama
	 * lo confirma antes.
	 *
	 * <p>De vidas mueve como mucho una, lo que falte para dejar el intento como pide {@link LifeOutcome}, según
	 * su reserva o su recuperación y los ajustes anteriores. No saca una vida puesta en juego ni pasa el máximo de
	 * {@code PAR-12}, y la que liberó un retiro, una cancelación o {@code keepLife} no se toca.
	 *
	 * <p>Un intento es de una sola cuenta: con movimientos en otra (otro alumno u otra cohorte), es
	 * {@code IllegalArgumentException}. Quien llama tiene bloqueado el intento: el bloqueo de acá es por cuenta, y dos
	 * ajustes a la vez del mismo intento en dos cuentas no se verían entre sí.
	 */
	AdjustmentReceipt adjust(SettlementAdjustment adjustment);

	/**
	 * Libera la reserva de un intento cancelado, sin asiento, aunque la cuenta esté cerrada. Sin reserva
	 * pendiente, {@code released = false}.
	 */
	ReleaseReceipt releaseLife(UUID cohortId, UUID studentId, UUID attemptId);

	/**
	 * Devuelve una vida por un intento de recuperación aprobado. Asegura y bloquea la cuenta; con la cuenta abierta y
	 * menos vidas que el máximo de {@code PAR-12}, escribe un {@code RECOVERY_CREDIT} de +1 con el intento de
	 * referencia y publica {@code LivesMoved}; en el máximo no escribe asiento y devuelve {@code recovered = false} (no
	 * es un error). En los dos casos deja constancia del intento, con la cuenta bloqueada: el mismo intento otra vez
	 * devuelve lo de la primera con {@code repeated} y no suma, aunque el alumno haya perdido una vida entre medio; con
	 * otra cuenta (otro alumno u otra cohorte) es {@code ProblemException} {@code conflict} (409). Lanza
	 * {@code account-closed} y {@code not-found} como {@link EconomyLedger#charge}.
	 *
	 * <p>Quien llama tiene bloqueado el intento ({@code challenges} lo cierra una sola vez): si dos cuentas distintas
	 * llegaran a la vez con el mismo intento, el único {@code (organization_id, attempt_id)} de la constancia hace de
	 * respaldo y la transacción de quien llama se deshace.
	 */
	RecoveryReceipt recoverLife(LifeRecovery recovery);
}
