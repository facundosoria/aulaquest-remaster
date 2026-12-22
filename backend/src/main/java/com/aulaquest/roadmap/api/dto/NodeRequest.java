package com.aulaquest.roadmap.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.roadmap.application.NodeInput;
import com.aulaquest.roadmap.domain.LivesPolicy;
import com.aulaquest.roadmap.domain.NodeType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.annotation.JsonDeserialize;

/** Crear o reemplazar un nodo. */
public record NodeRequest(UUID sectionId, NodeType type, String title, String description, String resourceUrl,
		UUID challengeId, LivesPolicy livesPolicy, Integer position, Instant availableFrom,
		@JsonDeserialize(using = RuleJson.class) JsonNode rule) {

	public NodeInput input() {
		return new NodeInput(sectionId, type, title, description, resourceUrl, challengeId, livesPolicy, position,
				availableFrom, rule);
	}
}
