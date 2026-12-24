package com.aulaquest.practical.domain;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.aulaquest.practical.domain.ReferenceRun.SuiteRun;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Las columnas {@code suites} y {@code suite_counts} de {@code practical_reference_run}. */
final class ReferenceRunJson {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private ReferenceRunJson() {
	}

	private record Count(String suiteId, int totalTests) {
	}

	static String suites(List<SuiteRun> suites) {
		return JSON.writeValueAsString(suites);
	}

	static List<SuiteRun> suites(String json) {
		return json == null ? List.of() : JSON.readValue(json, new TypeReference<List<SuiteRun>>() { });
	}

	/** Sin cantidades no se guarda nada: la corrida no aprobó. */
	static String counts(Map<String, Integer> counts) {
		return counts.isEmpty() ? null
				: JSON.writeValueAsString(counts.entrySet().stream()
						.map(e -> new Count(e.getKey(), e.getValue()))
						.toList());
	}

	static Map<String, Integer> counts(String json) {
		Map<String, Integer> counts = new LinkedHashMap<>();
		if (json != null) {
			JSON.readValue(json, new TypeReference<List<Count>>() { })
					.forEach(count -> counts.put(count.suiteId(), count.totalTests()));
		}
		return counts;
	}
}
