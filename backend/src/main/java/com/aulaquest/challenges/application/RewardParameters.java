package com.aulaquest.challenges.application;

import java.util.Map;

import com.aulaquest.administration.spi.ParameterKeys;
import com.aulaquest.administration.spi.Parameters;
import org.springframework.stereotype.Component;

/**
 * {@code PAR-01} (XP por dificultad), {@code PAR-03} (monedas por desafío) y {@code PAR-13} (techo de
 * reintentos) de la organización del hilo, leídos en el momento por {@code administration.spi}.
 * {@code PAR-04} no se usa ({@code PLAN.md} §11 n.º 144).
 */
@Component
class RewardParameters {

	private final Parameters parameters;

	RewardParameters(Parameters parameters) {
		this.parameters = parameters;
	}

	Map<?, ?> difficultyXp() {
		return parameters.effective(ParameterKeys.DIFFICULTY_XP, Map.class);
	}

	Map<?, ?> challengeCoins() {
		return parameters.effective(ParameterKeys.CHALLENGE_COINS, Map.class);
	}

	int maxRetries() {
		return parameters.effective(ParameterKeys.MAX_RETRIES, Integer.class);
	}
}
