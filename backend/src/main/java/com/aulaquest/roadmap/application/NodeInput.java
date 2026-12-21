package com.aulaquest.roadmap.application;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.roadmap.domain.LivesPolicy;
import com.aulaquest.roadmap.domain.NodeType;
import tools.jackson.databind.JsonNode;

/**
 * Lo que llega para crear o reemplazar un nodo. Al crear, {@code sectionId} es la de la ruta (si viene en el cuerpo,
 * tiene que ser la misma); al reemplazar, mueve el nodo. {@code type} y {@code challengeId} no cambian: al reemplazar
 * pueden no venir o venir iguales. {@code livesPolicy} sin valor es {@code STANDARD}.
 */
public record NodeInput(UUID sectionId, NodeType type, String title, String description, String resourceUrl,
		UUID challengeId, LivesPolicy livesPolicy, Integer position, Instant availableFrom, JsonNode rule) {
}
