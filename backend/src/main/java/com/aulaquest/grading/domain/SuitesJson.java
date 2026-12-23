package com.aulaquest.grading.domain;

import java.math.BigDecimal;
import java.util.List;

import com.aulaquest.grading.domain.rules.ResultLimits.CheckedSuite;
import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Las suites del resultado como se guardan en {@code grading_job.suites}: una lista JSON con los puntos exactos. */
final class SuitesJson {

	private static final JsonMapper JSON = JsonMapper.builder()
			.enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
			.build();

	private SuitesJson() {
	}

	/** Lo que se guarda de cada suite. Los nombres son los de la columna, no cambian. Sin motivo, no se escribe. */
	record Stored(String suiteId, BigDecimal earned, BigDecimal max, int passedTests, int totalTests,
			@JsonInclude(JsonInclude.Include.NON_NULL) String reason) {
	}

	static String write(List<CheckedSuite> suites) {
		return JSON.writeValueAsString(suites.stream()
				.map(s -> new Stored(s.suiteId(), s.earned(), s.max(), s.passedTests(), s.totalTests(), s.reason()))
				.toList());
	}

	static List<CheckedSuite> read(String json) {
		if (json == null) {
			return List.of();
		}
		List<Stored> stored = JSON.readValue(json, new TypeReference<List<Stored>>() { });
		return stored.stream()
				.map(s -> new CheckedSuite(s.suiteId(), s.earned().setScale(2), s.max().setScale(2), s.passedTests(),
						s.totalTests(), s.reason()))
				.toList();
	}
}
