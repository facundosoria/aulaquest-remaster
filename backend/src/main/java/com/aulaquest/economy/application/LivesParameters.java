package com.aulaquest.economy.application;

import java.util.Map;

import com.aulaquest.administration.spi.ParameterKeys;
import com.aulaquest.administration.spi.Parameters;
import org.springframework.stereotype.Component;

/**
 * Las vidas iniciales y el máximo ({@code PAR-12}) de la organización del hilo, leídos en el momento
 * por {@code administration.spi}. El viejo los pedía por cohorte a Cursos
 * ({@code acc/services/impl/accounts/CourseLifeParametersClient.java:24-26}); el valor por cohorte llega
 * con {@code courses-configuracion} ({@code PLAN.md} §11 n.º 89).
 */
@Component
class LivesParameters {

	private final Parameters parameters;

	LivesParameters(Parameters parameters) {
		this.parameters = parameters;
	}

	Lives current() {
		Map<?, ?> value = parameters.effective(ParameterKeys.LIVES, Map.class);
		return new Lives(whole(value.get("initial_lives")), whole(value.get("max_lives")));
	}

	/** {@code administration} ya revisó que sean enteros de 0 a 10 y que las iniciales no pasen el máximo. */
	private static int whole(Object value) {
		return ((Number) value).intValue();
	}

	record Lives(int initial, int max) {
	}
}
