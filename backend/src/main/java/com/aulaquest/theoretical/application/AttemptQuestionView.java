package com.aulaquest.theoretical.application;

import java.math.BigDecimal;
import java.util.Objects;

import com.aulaquest.theoretical.domain.Answer;
import com.aulaquest.theoretical.domain.AttemptQuestion;
import com.aulaquest.theoretical.domain.rules.PublicView;
import com.aulaquest.theoretical.domain.rules.QuestionType;
import tools.jackson.databind.JsonNode;

/**
 * Una pregunta de un intento como se muestra. <b>Es el único punto que arma lo que ve un alumno</b>:
 * {@link #forStudent} no recibe la clave (no puede ponerla) y el {@code payload} pasa por {@link PublicView}.
 * La clave y lo obtenido se agregan solo con {@link #withCorrection}, que llaman la revisión con la corrección
 * visible y la vista del personal ({@code PLAN.md} §11 n.º 153 y 160).
 *
 * @param earned lo obtenido; {@code null} si no corresponde mostrarlo
 * @param answerKey la clave; {@code null} si no corresponde mostrarla
 */
public record AttemptQuestionView(int position, QuestionType type, String statement, BigDecimal points,
		JsonNode payload, JsonNode answer, BigDecimal earned, JsonNode answerKey) {

	/**
	 * Lo que ve el alumno: posición, tipo, enunciado, puntos, la proyección pública en el orden de su intento y
	 * su respuesta. Sin clave ni puntos obtenidos.
	 *
	 * @param payload el de la versión que recibió el intento, sin la clave
	 * @param answer la guardada, o {@code null}
	 */
	static AttemptQuestionView forStudent(AttemptQuestion asked, QuestionType type, String statement, JsonNode payload,
			Answer answer) {
		return new AttemptQuestionView(asked.position(), type, statement, asked.points(),
				PublicView.of(type, payload, asked.displayOrder()), answer == null ? null : answer.answer(), null, null);
	}

	/** La misma pregunta con la clave y lo obtenido (si ya se corrigió). */
	AttemptQuestionView withCorrection(BigDecimal earned, JsonNode answerKey) {
		return new AttemptQuestionView(position, type, statement, points, payload, answer, earned,
				Objects.requireNonNull(answerKey));
	}
}
