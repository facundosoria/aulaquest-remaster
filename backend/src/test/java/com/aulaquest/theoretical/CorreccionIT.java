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
import static com.aulaquest.theoretical.Teorico.cargar;
import static com.aulaquest.theoretical.Teorico.elementos;
import static com.aulaquest.theoretical.Teorico.entrada;
import static com.aulaquest.theoretical.Teorico.porEnunciado;
import static com.aulaquest.theoretical.Teorico.pregunta;
import static com.aulaquest.theoretical.Teorico.preguntas;
import static com.aulaquest.theoretical.Teorico.responder;
import static org.assertj.core.api.Assertions.assertThat;

/** La nota de un intento teórico, corregida al entregar por {@code challenges} (criterios 16 y 17). */
@IntegrationTest
class CorreccionIT {

	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;

	@Autowired
	CorreccionIT(TestOrganizations organizations, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.jdbc = jdbc;
	}

	/** Criterio 16: 20 − 20 + 20 + 20 + 5 + 0 = 45. */
	@Test
	void las_seis_preguntas_dan_45() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID desafio = Teorico.publicado(curso, Map.of(),
				entrada(cargar(curso.docente(), cohorte, Teorico.opcionMultiple("Opción múltiple")), 20),
				entrada(cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("Verdadero o falso", true, -100)), 20),
				entrada(cargar(curso.docente(), cohorte, Teorico.respuestaCorta("Respuesta corta", "zanahoria")), 20),
				entrada(cargar(curso.docente(), cohorte, Teorico.numerica("Numérica", 3.14, 0.01)), 20),
				entrada(cargar(curso.docente(), cohorte, Teorico.emparejar("Emparejar")), 10),
				entrada(cargar(curso.docente(), cohorte, Teorico.ordenar("Ordenar")), 10));
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		List<Map<String, Object>> vistas = list(preguntas(curso.alumno(), intento));

		responder(curso.alumno(), intento, posicion(vistas, "Opción múltiple"), Map.of("selected", List.of("b")))
				.expectStatus().isOk();
		responder(curso.alumno(), intento, posicion(vistas, "Verdadero o falso"), Map.of("value", false))
				.expectStatus().isOk();
		responder(curso.alumno(), intento, posicion(vistas, "Respuesta corta"), Map.of("text", "Zanahória "))
				.expectStatus().isOk();
		responder(curso.alumno(), intento, posicion(vistas, "Numérica"), Map.of("value", 3.15)).expectStatus().isOk();
		responder(curso.alumno(), intento, posicion(vistas, "Emparejar"),
				Map.of("pairs", Map.of("l1", "r1", "l2", "r2", "l3", "r4", "l4", "r3"))).expectStatus().isOk();

		assertThat(body(entregar(curso.alumno(), intento).expectStatus().isOk())).containsEntry("score", 45.0)
				.containsEntry("passed", false);
		assertThat(jdbc.queryForList("SELECT earned::text FROM theoretical_attempt_question WHERE attempt_id = ?"
				+ " ORDER BY position", String.class, intento))
				.containsExactly("20.00", "-20.00", "20.00", "20.00", "5.00", "0.00");
	}

	/** Criterio 17: todo mal con penalidad no baja de 0. */
	@Test
	void todo_mal_con_penalidad_da_0() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID desafio = Teorico.publicado(curso, Map.of(),
				entrada(cargar(curso.docente(), cohorte, pregunta("MULTIPLE_CHOICE", "Opción múltiple",
						Map.of("options", elementos("a", "Rojo", "b", "Verde"), "multiple", false),
						Map.of("mode", "SINGLE", "correct", "b", "floor", -100))), 50),
				entrada(cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("Verdadero o falso", true, -100)), 50));
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		List<Map<String, Object>> vistas = list(preguntas(curso.alumno(), intento));
		responder(curso.alumno(), intento, posicion(vistas, "Opción múltiple"), Map.of("selected", List.of("a")))
				.expectStatus().isOk();
		responder(curso.alumno(), intento, posicion(vistas, "Verdadero o falso"), Map.of("value", false))
				.expectStatus().isOk();

		assertThat(body(entregar(curso.alumno(), intento).expectStatus().isOk())).containsEntry("score", 0.0)
				.containsEntry("passed", false);
		assertThat(jdbc.queryForList("SELECT earned::text FROM theoretical_attempt_question WHERE attempt_id = ?",
				String.class, intento)).containsOnly("-50.00");
	}

	private static int posicion(List<Map<String, Object>> vistas, String enunciado) {
		return (Integer) porEnunciado(vistas, enunciado).get("position");
	}
}
