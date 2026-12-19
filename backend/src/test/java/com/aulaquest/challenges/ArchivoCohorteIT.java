package com.aulaquest.challenges;

import java.util.Map;
import java.util.UUID;

import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;

/** Criterio 23: con un intento abierto, {@code courses} no archiva la cohorte. */
@IntegrationTest
class ArchivoCohorteIT {

	private final TestOrganizations organizations;
	private final DesafiosIT.Contenido contenido;
	private final JdbcTemplate jdbc;

	@Autowired
	ArchivoCohorteIT(TestOrganizations organizations, DesafiosIT.Contenido contenido, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.contenido = contenido;
		this.jdbc = jdbc;
	}

	@Test
	void un_intento_abierto_frena_el_archivo_de_la_cohorte_hasta_que_se_cierra() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of(), 80);
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());

		Desafios.archivarCohorte(curso.docente(), curso.cohorte(), curso.inscripcion()).expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.type").isEqualTo(Desafios.PROBLEM + "cohort-archive-blocked")
				.jsonPath("$.reason").isEqualTo("OPEN_CHALLENGE_ATTEMPTS");
		assertThat(estado(curso)).isEqualTo("ACTIVE");

		entregar(curso.alumno(), intento).expectStatus().isOk();
		Desafios.archivarCohorte(curso.docente(), curso.cohorte()).expectStatus().isOk();
		assertThat(estado(curso)).isEqualTo("ARCHIVED");
		// Con la cohorte archivada no se abre otro intento.
		Desafios.problema(abrir(curso.alumno(), desafio), 409, "challenge-not-open");
	}

	private String estado(Desafios.Curso curso) {
		return jdbc.queryForObject("SELECT status FROM courses_cohort WHERE id = ?", String.class, curso.cohorte().id());
	}
}
