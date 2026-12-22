package com.aulaquest.practical.domain;

import java.util.List;

import com.aulaquest.practical.domain.rules.Score.SuitePoints;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Los puntos por suite como se guardan en {@code practical_submission.suite_points}. */
final class SuitePointsJson {

	private static final JsonMapper JSON = JsonMapper.builder()
			.enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
			.build();

	private SuitePointsJson() {
	}

	static String write(List<SuitePoints> suites) {
		return JSON.writeValueAsString(suites);
	}

	static List<SuitePoints> read(String json) {
		if (json == null) {
			return List.of();
		}
		return JSON.readValue(json, new TypeReference<List<SuitePoints>>() { }).stream()
				.map(s -> new SuitePoints(s.suiteId(), s.points(), s.earnedPoints().setScale(2)))
				.toList();
	}
}
