package com.aulaquest.economy.application;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Cómo quedó un ajuste manual.
 *
 * @param repeated el mismo pedido ya se había hecho: no se movió nada
 */
public record GrantResult(UUID grantId, String operation, BigDecimal amount, String concept, List<Applied> applied,
		List<Skipped> skipped, boolean repeated) {

	public record Applied(UUID studentId, UUID entryId, BigDecimal balanceAfter) {
	}

	/** @param reason {@code SELF_GRANT}, {@code ACCOUNT_NOT_FOUND}, {@code ACCOUNT_CLOSED} o {@code INSUFFICIENT_FUNDS} */
	public record Skipped(UUID studentId, String reason) {
	}
}
