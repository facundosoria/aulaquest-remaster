package com.aulaquest.administration.application;

import java.util.List;

import com.aulaquest.administration.domain.rules.RuleError;

/** Si un valor se aceptaría, y si no, por qué. */
public record ValidationView(boolean valid, List<RuleError> errors) {

	static ValidationView of(List<RuleError> errors) {
		return new ValidationView(errors.isEmpty(), errors);
	}
}
