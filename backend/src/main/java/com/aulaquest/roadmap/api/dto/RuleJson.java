package com.aulaquest.roadmap.api.dto;

import com.aulaquest.roadmap.domain.rules.RuleParser;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ValueDeserializer;

/**
 * Lee la regla de un pedido con {@link RuleParser#readTree}: una clave repetida es 400. El lector de Jackson se
 * quedaría con la última y {@code RuleParser} no vería la primera. JSON {@code null} no llega acá: es "sin regla".
 */
public class RuleJson extends ValueDeserializer<JsonNode> {

	@Override
	public JsonNode deserialize(JsonParser parser, DeserializationContext context) {
		return RuleParser.readTree(parser);
	}
}
