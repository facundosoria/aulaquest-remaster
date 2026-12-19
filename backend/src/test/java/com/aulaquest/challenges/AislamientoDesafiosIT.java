package com.aulaquest.challenges;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.challenges.Desafios.BASE;
import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.editar;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.get;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.challenges.Desafios.publicado;

/** Criterio 24: lo de una organización no existe para otra. */
@IntegrationTest
class AislamientoDesafiosIT {

	private final TestOrganizations organizations;
	private final DesafiosIT.Contenido contenido;

	@Autowired
	AislamientoDesafiosIT(TestOrganizations organizations, DesafiosIT.Contenido contenido) {
		this.organizations = organizations;
		this.contenido = contenido;
	}

	@Test
	void el_desafio_el_intento_y_los_resultados_de_otra_organizacion_dan_404() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of(), 80);
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());

		TestOrganization otra = organizations.create();
		RestTestClient admin = otra.as(Role.ADMIN);
		RestTestClient docente = otra.as(Role.PROFESSOR);
		RestTestClient alumno = otra.as(Role.STUDENT);
		for (RestTestClient quien : List.of(admin, docente, alumno)) {
			problema(get(quien, BASE + "/challenges/{id}", desafio), 404, "not-found");
			problema(get(quien, BASE + "/attempts/{id}", intento), 404, "not-found");
			problema(get(quien, BASE + "/cohorts/{id}/challenges", curso.cohorte().id()), 404, "not-found");
		}
		for (RestTestClient quien : List.of(admin, docente)) {
			problema(get(quien, BASE + "/challenges/{id}/results", desafio), 404, "not-found");
			problema(editar(quien, desafio, Map.of("title", "Ajeno")), 404, "not-found");
			problema(Desafios.publicar(quien, desafio), 404, "not-found");
			problema(Desafios.archivar(quien, desafio), 404, "not-found");
			problema(Desafios.crearPedido(quien, curso.cohorte().id(), Map.of()), 404, "not-found");
		}
		problema(abrir(alumno, desafio), 404, "not-found");
		problema(entregar(alumno, intento), 404, "not-found");
		problema(get(alumno, BASE + "/challenges/{id}/attempts/me", desafio), 404, "not-found");
		problema(get(alumno, BASE + "/cohorts/{id}/results/me", curso.cohorte().id()), 404, "not-found");

		// Lo suyo sigue intacto.
		entregar(curso.alumno(), intento).expectStatus().isOk();
	}
}
