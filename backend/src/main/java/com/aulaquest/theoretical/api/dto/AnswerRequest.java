package com.aulaquest.theoretical.api.dto;

import tools.jackson.databind.JsonNode;

/** La respuesta de una pregunta, con la forma de su tipo. */
public record AnswerRequest(JsonNode answer) {
}
