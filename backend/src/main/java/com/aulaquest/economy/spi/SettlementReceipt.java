package com.aulaquest.economy.spi;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * @param coinEntryId el {@code CHALLENGE_CREDIT}, o {@code null} si no hubo premio (0 monedas, o la
 *     cuenta ya estaba en el máximo)
 * @param lifeEntryId el {@code CHALLENGE_DEBIT}, o {@code null} si no perdió una vida
 * @param repeated el intento ya estaba liquidado: no se movió nada
 */
public record SettlementReceipt(UUID coinEntryId, UUID lifeEntryId, BigDecimal balanceAfter, int livesAfter,
		boolean lifeLost, boolean repeated) {
}
