package com.aulaquest.market.api.dto;

import java.math.BigDecimal;
import java.time.Instant;

import com.aulaquest.economy.spi.ChallengeScope;
import com.aulaquest.economy.spi.ConsumptionRule;
import com.aulaquest.market.application.OfferInput;
import com.aulaquest.market.domain.rules.Mechanics;

/**
 * Editar una oferta: un campo ausente o en {@code null} queda como estaba, así que no se vuelve a "sin
 * stock" ni a "sin vencimiento"; una descripción vacía la borra. {@code templateKey} está para
 * rechazarlo: la plantilla no cambia.
 */
public record OfferUpdateRequest(String templateKey, String name, String description, Integer price,
		Integer totalStock, Instant expiresAt, Boolean active, Integer uses, Integer durationMinutes,
		BigDecimal multiplier, ChallengeScope challengeScope, Boolean usableInExams, ConsumptionRule consumptionRule,
		Integer livesGranted) {

	public OfferInput input() {
		return new OfferInput(templateKey, name, description, price, totalStock, expiresAt, active, new Mechanics(uses,
				durationMinutes, multiplier, challengeScope, usableInExams, consumptionRule, livesGranted));
	}
}
