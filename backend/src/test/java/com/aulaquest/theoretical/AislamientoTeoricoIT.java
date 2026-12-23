package com.aulaquest.theoretical;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.get;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.challenges.Desafios.put;
import static com.aulaquest.theoretical.Teorico.BASE;
import static com.aulaquest.theoretical.Teorico.cargar;
import static com.aulaquest.theoretical.Teorico.componerCon;
import static com.aulaquest.theoretical.Teorico.entrada;
import static com.aulaquest.theoretical.Teorico.preguntas;
import static com.aulaquest.theoretical.Teorico.responder;
import static com.aulaquest.theoretical.Teorico.revision;
import static com.aulaquest.theoretical.Corregibles.foto;
import static com.aulaquest.theoretical.Corregibles.guardar;
import static org.assertj.core.api.Assertions.assertThat;

/** Criterio 20: lo de una organización no existe para otra. */
@IntegrationTest
class AislamientoTeoricoIT {

	private final TestOrganizations organizations;

	private final JdbcTemplate jdbc;

	@Autowired
	AislamientoTeoricoIT(TestOrganizations organizations, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.jdbc = jdbc;
	}

	@Test
	void la_pregunta_la_composicion_y_el_intento_de_otra_organizacion_dan_404() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID pregunta = cargar(curso.docente(), curso.cohorte().id(), Teorico.verdaderoFalso("Ajena", true, 0));
		UUID desafio = Teorico.publicado(curso, Map.of(), entrada(pregunta, 100));
		UUID borrador = Desafios.crear(curso.docente(), curso.cohorte().id(), Map.of());
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());

		TestOrganization otra = organizations.create();
		Desafios.Curso suyo = Desafios.curso(otra);
		RestTestClient docente = suyo.docente();
		for (RestTestClient quien : List.of(docente, otra.as(Role.ADMIN))) {
			problema(get(quien, BASE + "/challenges/{id}/composition", desafio), 404, "not-found");
			problema(revision(quien, intento), 404, "not-found");
		}
		problema(get(docente, BASE + "/questions/{id}", pregunta), 404, "not-found");
		problema(put(docente, BASE + "/questions/{id}", Teorico.verdaderoFalso("x", true, 0), pregunta), 404, "not-found");
		problema(docente.delete().uri(BASE + "/questions/{id}", pregunta).exchange(), 404, "not-found");
		problema(get(docente, BASE + "/cohorts/{id}/questions", curso.cohorte().id()), 404, "not-found");
		problema(Teorico.cargarPedido(docente, curso.cohorte().id(), Teorico.verdaderoFalso("x", true, 0)), 404,
				"not-found");
		problema(componerCon(docente, borrador, entrada(cargar(docente, suyo.cohorte().id(),
				Teorico.verdaderoFalso("Mía", true, 0)), 100)), 404, "not-found");
		problema(preguntas(suyo.alumno(), intento), 404, "not-found");
		problema(responder(suyo.alumno(), intento, 1, Map.of("value", true)), 404, "not-found");
		problema(revision(suyo.alumno(), intento), 404, "not-found");

		// Componer lo suyo con una pregunta de la otra: 400, como una de otra cohorte.
		UUID propio = Desafios.crear(docente, suyo.cohorte().id(), Map.of());
		problema(componerCon(docente, propio, entrada(pregunta, 100)), 400, "validation-error");
	}

	/** Criterio 15 de {@code theoretical-correccion}: ni la lista ni la corrección, y la otra no cambia. */
	@Test
	void la_lista_y_la_correccion_de_otra_organizacion_dan_404_y_no_cambian_nada() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID intento = Corregibles.enCorreccion(curso, Map.of());
		String antes = foto(jdbc, intento);
		TestOrganization otra = organizations.create();
		Desafios.Curso suyo = Desafios.curso(otra);
		String desafio = jdbc.queryForObject("SELECT challenge_id FROM theoretical_grading WHERE attempt_id = ?",
				String.class, intento);

		for (RestTestClient quien : List.of(suyo.docente(), otra.as(Role.ADMIN), otra.as(Role.GESTOR))) {
			problema(get(quien, BASE + "/cohorts/{id}/gradings", curso.cohorte().id()), 404, "not-found");
		}
		for (RestTestClient quien : List.of(suyo.docente(), otra.as(Role.GESTOR))) {
			problema(guardar(quien, intento, 25, 25), 404, "not-found");
		}
		// Con el desafío ajeno como filtro en la cohorte propia: nada.
		assertThat(body(get(suyo.docente(), BASE + "/cohorts/{id}/gradings?challengeId={c}", suyo.cohorte().id(), desafio)
				.expectStatus().isOk())).containsEntry("totalItems", 0);
		assertThat(foto(jdbc, intento)).isEqualTo(antes);
	}
}
