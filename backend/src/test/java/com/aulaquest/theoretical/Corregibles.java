package com.aulaquest.theoretical;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.Desafios;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.put;
import static com.aulaquest.theoretical.Teorico.cargar;
import static com.aulaquest.theoretical.Teorico.entrada;
import static com.aulaquest.theoretical.Teorico.responder;

/** Lo que repiten los tests de la corrección manual: un intento en corrección y el guardado del docente. */
final class Corregibles {

	private Corregibles() {
	}

	/**
	 * Un intento entregado con verdadero o falso bien (50) y dos abiertas respondidas (25 y 25), que son las
	 * posiciones 2 y 3.
	 */
	static UUID enCorreccion(Desafios.Curso curso, Map<String, Object> datos) {
		return entregado(curso, publicado(curso, datos));
	}

	static UUID publicado(Desafios.Curso curso, Map<String, Object> datos) {
		UUID cohorte = curso.cohorte().id();
		return Teorico.publicado(curso, datos,
				entrada(cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("VF", true, 0)), 50),
				entrada(cargar(curso.docente(), cohorte, Teorico.pregunta("OPEN_ANSWER", "Uno", Map.of(), Map.of())), 25),
				entrada(cargar(curso.docente(), cohorte, Teorico.pregunta("OPEN_ANSWER", "Dos", Map.of(), Map.of())), 25));
	}

	static UUID entregado(Desafios.Curso curso, UUID desafio) {
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		responder(curso.alumno(), intento, 1, Map.of("value", true)).expectStatus().isOk();
		responder(curso.alumno(), intento, 2, Map.of("text", "Uno")).expectStatus().isOk();
		responder(curso.alumno(), intento, 3, Map.of("text", "Dos")).expectStatus().isOk();
		entregar(curso.alumno(), intento).expectStatus().isOk();
		return intento;
	}

	static Map<String, Object> puntaje(Object posicion, Object puntos, String devolucion) {
		Map<String, Object> puntaje = new java.util.HashMap<>();
		puntaje.put("position", posicion);
		puntaje.put("points", puntos);
		puntaje.put("feedback", devolucion);
		return puntaje;
	}

	static RestTestClient.ResponseSpec guardar(RestTestClient quien, UUID intento, List<Map<String, Object>> puntajes) {
		return put(quien, Teorico.BASE + "/attempts/{id}/grading", Map.of("scores", puntajes), intento);
	}

	/** Los dos puntajes, sin devolución. */
	static RestTestClient.ResponseSpec guardar(RestTestClient quien, UUID intento, Object dos, Object tres) {
		return guardar(quien, intento, List.of(puntaje(2, dos, null), puntaje(3, tres, null)));
	}

	/** El intento, sus puntos y devoluciones, la corrección y los asientos: para ver que nada se movió. */
	static String foto(JdbcTemplate jdbc, UUID intento) {
		return jdbc.queryForList("SELECT status, score, coins_awarded FROM challenges_attempt WHERE id = ?", intento)
				+ "" + jdbc.queryForList("SELECT earned, feedback FROM theoretical_attempt_question WHERE attempt_id = ?"
						+ " ORDER BY position", intento)
				+ jdbc.queryForList("SELECT graded_by, graded_at, done_at FROM theoretical_grading WHERE attempt_id = ?",
						intento)
				+ jdbc.queryForList("SELECT type, amount FROM economy_coin_entry WHERE reference_id = ?", intento)
				+ jdbc.queryForList("SELECT kind FROM notifications_notification WHERE reference_id = ?", intento);
	}
}
