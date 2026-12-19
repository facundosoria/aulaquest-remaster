package com.aulaquest.theoretical.application;

import com.aulaquest.theoretical.domain.rules.QuestionType;
import tools.jackson.databind.JsonNode;

/** Una pregunta como llega: tipo, enunciado, lo que ve el alumno y la clave. */
public record QuestionInput(QuestionType type, String statement, JsonNode payload, JsonNode answerKey) {
}
