package com.aulaquest.reporting.domain.risk;

import java.util.List;
import java.util.Objects;

/** El nivel de un alumno y los factores que lo dieron, en el orden en que se miraron. */
public record RiskAssessment(RiskLevel level, List<RiskFactor> factors) {

	public RiskAssessment {
		Objects.requireNonNull(level);
		factors = List.copyOf(factors);
	}
}
