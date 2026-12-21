package com.aulaquest.roadmap.api.dto;

import java.time.Instant;

import com.aulaquest.roadmap.application.SectionInput;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.annotation.JsonDeserialize;

/** Crear o reemplazar una sección. {@code rule}: la regla de desbloqueo, o nada. */
public record SectionRequest(String name, Integer position, Instant availableFrom,
		@JsonDeserialize(using = RuleJson.class) JsonNode rule) {

	public SectionInput input() {
		return new SectionInput(name, position, availableFrom, rule);
	}
}
