package com.aulaquest.theoretical.domain.grading;

import java.math.BigDecimal;

import com.aulaquest.theoretical.domain.rules.QuestionType;
import tools.jackson.databind.JsonNode;

/**
 * Corrige la respuesta de un tipo contra su clave, como el viejo ({@code th/grading/Corrector.java:29-43}):
 * una función pura que no sabe de puntos ni de base. Nunca lanza: sin respuesta o mal formada, 0.
 */
public interface Corrector {

	QuestionType type();

	/**
	 * @param key la clave, ya revisada al cargar la pregunta
	 * @param answer la respuesta guardada, o {@code null} si no respondió
	 * @return la fracción acertada, de 0 a 1; negativa, hasta -1, solo con penalidad y mal respondida
	 */
	BigDecimal score(JsonNode key, JsonNode answer);
}
