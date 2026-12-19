package com.aulaquest.administration.domain.rules;

/**
 * Por qué no se acepta un valor.
 *
 * @param field dónde está el problema: {@code value}, o {@code value.<campo>} dentro de un objeto
 * @param message escrito para quien cargó el valor
 */
public record RuleError(String field, String message) {

	static final String VALUE = "value";

	static RuleError ofValue(String message) {
		return new RuleError(VALUE, message);
	}

	static RuleError ofField(Object field, String message) {
		return new RuleError(VALUE + "." + field, message);
	}
}
