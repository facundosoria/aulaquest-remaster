package com.aulaquest.economy.spi;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Un cobro.
 *
 * @param amount positivo, con hasta dos decimales
 * @param referenceId lo que lo causa (la orden): la misma referencia no se cobra dos veces
 * @param description hasta 100 caracteres; queda en el libro
 */
public record Charge(UUID cohortId, UUID studentId, BigDecimal amount, ChargeKind kind, UUID referenceId,
		String description) {
}
