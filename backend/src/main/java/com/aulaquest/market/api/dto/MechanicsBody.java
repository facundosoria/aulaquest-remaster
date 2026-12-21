package com.aulaquest.market.api.dto;

import java.math.BigDecimal;

import com.aulaquest.economy.spi.ChallengeScope;
import com.aulaquest.economy.spi.ConsumptionRule;
import com.aulaquest.market.domain.rules.Mechanics;

/** La mecánica de una plantilla: lo que copia una oferta nueva. Un campo que no es del tipo va vacío. */
public record MechanicsBody(Integer uses, Integer durationMinutes, BigDecimal multiplier, ChallengeScope challengeScope,
		Boolean usableInExams, ConsumptionRule consumptionRule, Integer livesGranted) {

	static MechanicsBody of(Mechanics mechanics) {
		return new MechanicsBody(mechanics.uses(), mechanics.durationMinutes(), mechanics.multiplier(),
				mechanics.challengeScope(), mechanics.usableInExams(), mechanics.consumptionRule(), mechanics.livesGranted());
	}
}
