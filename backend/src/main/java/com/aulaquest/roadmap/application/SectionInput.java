package com.aulaquest.roadmap.application;

import java.time.Instant;

import tools.jackson.databind.JsonNode;

/** Lo que llega para crear o reemplazar una sección. Lo que no viene queda sin valor. */
public record SectionInput(String name, Integer position, Instant availableFrom, JsonNode rule) {
}
