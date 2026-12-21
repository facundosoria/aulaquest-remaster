package com.aulaquest.market.api.dto;

import java.math.BigDecimal;
import java.time.Instant;

import com.aulaquest.economy.spi.ChallengeScope;
import com.aulaquest.economy.spi.ConsumptionRule;
import com.aulaquest.market.application.OfferInput;
import com.aulaquest.market.domain.rules.Mechanics;

/**
 * Publicar una oferta. Lo que no viene se copia de la plantilla; un campo de mecánica que no es del
 * tipo de la plantilla es 400. Lo revisa {@code OfferService}.
 *
 * @param totalStock {@code null}: sin límite
 * @param expiresAt {@code null}: sin vencimiento
 */
public record OfferCreateRequest(String templateKey, String name, String description, Integer price,
		Integer totalStock, Instant expiresAt, Integer uses, Integer durationMinutes, BigDecimal multiplier,
		ChallengeScope challengeScope, Boolean usableInExams, ConsumptionRule consumptionRule, Integer livesGranted) {

	public OfferInput input() {
		return new OfferInput(templateKey, name, description, price, totalStock, expiresAt, null, new Mechanics(uses,
				durationMinutes, multiplier, challengeScope, usableInExams, consumptionRule, livesGranted));
	}
}
