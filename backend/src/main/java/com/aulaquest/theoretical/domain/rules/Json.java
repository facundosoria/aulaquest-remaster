package com.aulaquest.theoretical.domain.rules;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * El JSON de {@code theoretical}: los decimales se leen exactos ({@code BigDecimal}) y lo que se mide
 * es el texto serializado, contado en caracteres (puntos de código).
 */
public final class Json {

	private static final JsonMapper JSON = JsonMapper.builder()
			.enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
			.build();

	private Json() {
	}

	public static JsonNode parse(String json) {
		return json == null ? null : JSON.readTree(json);
	}

	public static String write(JsonNode node) {
		return JSON.writeValueAsString(node);
	}

	/** Lo mismo, leído otra vez con decimales exactos: lo que llega por HTTP puede venir en {@code double}. */
	public static JsonNode exact(JsonNode node) {
		return node == null ? null : parse(write(node));
	}

	/** Largo del JSON serializado, en caracteres. */
	public static int length(JsonNode node) {
		String text = write(node);
		return text.codePointCount(0, text.length());
	}

	static ObjectNode object() {
		return JsonNodeFactory.instance.objectNode();
	}

	static ArrayNode array() {
		return JsonNodeFactory.instance.arrayNode();
	}
}
