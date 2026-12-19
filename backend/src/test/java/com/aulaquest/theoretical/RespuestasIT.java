package com.aulaquest.theoretical;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.list;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.theoretical.Teorico.cargar;
import static com.aulaquest.theoretical.Teorico.entrada;
import static com.aulaquest.theoretical.Teorico.preguntas;
import static com.aulaquest.theoretical.Teorico.responder;
import static org.assertj.core.api.Assertions.assertThat;

/** Guardar respuestas (criterios 13 y 14). */
@IntegrationTest
class RespuestasIT {

	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;

	@Autowired
	RespuestasIT(TestOrganizations organizations, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.jdbc = jdbc;
	}

	/** Criterio 13: la segunda reemplaza a la primera; otra forma o más de 5.000 caracteres, 400. */
	@Test
	void guardar_otra_vez_reemplaza_y_una_respuesta_de_otra_forma_da_400() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID intento = abierto(curso);

		assertThat(body(responder(curso.alumno(), intento, 1, Map.of("value", true)).expectStatus().isOk()))
				.containsEntry("position", 1);
		responder(curso.alumno(), intento, 1, Map.of("value", false)).expectStatus().isOk();
		responder(curso.alumno(), intento, 2, Map.of("selected", List.of("b"))).expectStatus().isOk();

		for (Object mala : List.of(Map.of("value", "true"), Map.of("value", true, "extra", 1), Map.of())) {
			problema(responder(curso.alumno(), intento, 1, mala), 400, "validation-error");
		}
		problema(responder(curso.alumno(), intento, 2, Map.of("selected", List.of("z"))), 400, "validation-error");
		problema(responder(curso.alumno(), intento, 2, Map.of("selected", List.of("a", "a"))), 400, "validation-error");
		problema(responder(curso.alumno(), intento, 3, Map.of("value", true)), 404, "not-found");
		// 5.001 caracteres serializada: pasa el tope antes de mirar la forma.
		String larga = "x".repeat(5_001 - "{\"value\":\"\"}".length());
		problema(responder(curso.alumno(), intento, 1, Map.of("value", larga)), 400, "validation-error");

		assertThat(list(preguntas(curso.alumno(), intento))).extracting(p -> p.get("answer"))
				.containsExactly(Map.of("value", false), Map.of("selected", List.of("b")));
		assertThat(jdbc.queryForObject("SELECT count(*) FROM theoretical_answer WHERE attempt_id = ?", Integer.class,
				intento)).isEqualTo(2);
	}

	/** Criterio 14: cerrado, o abierto con la hora pasada, 409 attempt-closed y nada cambia. */
	@Test
	void con_el_intento_cerrado_o_vencido_guardar_da_409() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID cerrado = abierto(curso);
		responder(curso.alumno(), cerrado, 1, Map.of("value", true)).expectStatus().isOk();
		entregar(curso.alumno(), cerrado).expectStatus().isOk();

		problema(responder(curso.alumno(), cerrado, 1, Map.of("value", false)), 409, "attempt-closed");
		problema(responder(curso.alumno(), cerrado, 2, Map.of("selected", List.of("b"))), 409, "attempt-closed");
		problema(preguntas(curso.alumno(), cerrado), 409, "attempt-closed");
		assertThat(jdbc.queryForList("SELECT answer::text FROM theoretical_answer WHERE attempt_id = ?", String.class,
				cerrado)).containsExactly("{\"value\": true}");

		Desafios.Curso otro = Desafios.curso(organizations.create());
		UUID vencido = abierto(otro, Map.of("timeLimitMinutes", 30));
		jdbc.update("UPDATE challenges_attempt SET expires_at = now() - interval '1 second' WHERE id = ?", vencido);
		problema(responder(otro.alumno(), vencido, 1, Map.of("value", true)), 409, "attempt-closed");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM theoretical_answer WHERE attempt_id = ?", Integer.class,
				vencido)).isZero();
	}

	private static UUID abierto(Desafios.Curso curso) {
		return abierto(curso, Map.of());
	}

	/** Un intento abierto de un desafío con verdadero o falso (1) y opción múltiple (2). */
	private static UUID abierto(Desafios.Curso curso, Map<String, Object> datos) {
		UUID cohorte = curso.cohorte().id();
		UUID desafio = Teorico.publicado(curso, datos,
				entrada(cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("Verdadero o falso", true, 0)), 50),
				entrada(cargar(curso.docente(), cohorte, Teorico.opcionMultiple("Opción múltiple")), 50));
		return id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
	}
}
