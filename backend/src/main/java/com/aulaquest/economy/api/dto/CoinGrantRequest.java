package com.aulaquest.economy.api.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.aulaquest.economy.application.GrantInput;
import com.aulaquest.economy.domain.rules.GrantConcept;
import com.aulaquest.economy.domain.rules.GrantOperation;

/**
 * Un ajuste manual. Lo que falte o sobre lo revisa {@code GrantService}.
 *
 * @param grantId lo pone quien pide: repetir el pedido con el mismo id devuelve lo mismo
 * @param amount positivo, hasta dos decimales y hasta 1.000.000
 * @param reason solo con {@code OTHER}, y ahí obligatorio: hasta 100 caracteres
 * @param studentIds de 1 a 200, sin repetir
 */
public record CoinGrantRequest(UUID grantId, GrantOperation operation, BigDecimal amount, GrantConcept concept,
		String reason, List<UUID> studentIds) {

	public GrantInput input() {
		return new GrantInput(grantId, operation, amount, concept, reason, studentIds);
	}
}
