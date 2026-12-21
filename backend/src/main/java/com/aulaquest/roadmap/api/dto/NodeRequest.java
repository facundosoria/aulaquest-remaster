package com.aulaquest.roadmap.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.roadmap.application.NodeInput;
import com.aulaquest.roadmap.domain.LivesPolicy;
import com.aulaquest.roadmap.domain.NodeType;
import tools.jackson.databind.JsonNode;

/** Crear o reemplazar un nodo. */
public record NodeRequest(UUID sectionId, NodeType type, String title, String description, String resourceUrl,
		UUID challengeId, LivesPolicy livesPolicy, Integer position, Instant availableFrom, JsonNode rule) {

	public NodeInput input() {
		return new NodeInput(sectionId, type, title, description, resourceUrl, challengeId, livesPolicy, position,
				availableFrom, rule);
	}
}
