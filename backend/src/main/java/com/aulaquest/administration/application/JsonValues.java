package com.aulaquest.administration.application;

import java.util.Map;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Los valores se guardan como JSON y se leen como los deja Jackson: números, textos, booleanos,
 * mapas, listas o {@code null}. Los decimales se leen exactos ({@code BigDecimal}).
 */
final class JsonValues {

	private static final JsonMapper JSON = JsonMapper.builder()
			.enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
			.build();

	private JsonValues() {
	}

	static Object read(String json) {
		return json == null ? null : JSON.readValue(json, Object.class);
	}

	static Map<String, Object> readObject(String json) {
		return JSON.readValue(json, new TypeReference<Map<String, Object>>() { });
	}

	static String write(Object value) {
		return JSON.writeValueAsString(value);
	}
}
