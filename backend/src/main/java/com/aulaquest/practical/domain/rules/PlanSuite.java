package com.aulaquest.practical.domain.rules;

import java.util.List;

/**
 * Una suite del plan de corrida de un desafío práctico, ya revisada por {@link ContentRules}.
 *
 * @param selectors      qué pruebas corre; los interpreta el worker según el perfil
 * @param timeoutSeconds el tiempo de la suite
 * @param points         el peso de la suite en la nota, de 1 a 1.000
 */
public record PlanSuite(String id, List<String> selectors, int timeoutSeconds, int points) {

	public PlanSuite {
		selectors = List.copyOf(selectors);
	}
}
