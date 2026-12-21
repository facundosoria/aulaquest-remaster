package com.aulaquest.roadmap;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.roadmap.Camino.borrarNodo;
import static com.aulaquest.roadmap.Camino.borrarSeccion;
import static com.aulaquest.roadmap.Camino.crearNodo;
import static com.aulaquest.roadmap.Camino.crearSeccion;
import static com.aulaquest.roadmap.Camino.nodo;
import static com.aulaquest.roadmap.Camino.nodoDeDesafio;
import static com.aulaquest.roadmap.Camino.reemplazarNodo;
import static com.aulaquest.roadmap.Camino.reemplazarSeccion;
import static com.aulaquest.roadmap.Camino.seccion;
import static com.aulaquest.roadmap.Camino.seccionHoja;
import static com.aulaquest.roadmap.Camino.ver;
import static com.aulaquest.roadmap.Camino.y;
import static org.assertj.core.api.Assertions.assertThat;

/** Criterio 27: lo de otra organización no existe, ni en la ruta ni en el cuerpo. */
@IntegrationTest
class AislamientoRoadmapIT {

	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;

	@Autowired
	AislamientoRoadmapIT(TestOrganizations organizations, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.jdbc = jdbc;
	}

	@Test
	void la_estructura_de_otra_organizacion_es_404_en_la_ruta_y_400_en_el_cuerpo() {
		Desafios.Curso deA = Desafios.curso(organizations.create());
		UUID cohorteA = deA.cohorte().id();
		UUID seccionA = seccion(deA.docente(), cohorteA, "Unidad A");
		UUID desafioA = Desafios.crear(deA.docente(), cohorteA, Map.of());
		UUID nodoA = nodoDeDesafio(deA.docente(), seccionA, desafioA);

		Desafios.Curso deB = Desafios.curso(organizations.create());
		UUID cohorteB = deB.cohorte().id();
		UUID seccionB = seccion(deB.docente(), cohorteB, "Unidad B");
		UUID nodoB = Desafios.id(crearNodo(deB.docente(), seccionB, Map.of("title", "Lectura")).expectStatus().isCreated());

		for (RestTestClient deOtra : List.of(deB.docente(), deB.escuela().as(Role.ADMIN), deB.escuela().as(Role.GESTOR))) {
			problema(ver(deOtra, cohorteA), 404, "not-found");
			problema(crearSeccion(deOtra, cohorteA, Map.of("name", "Intrusa")), 404, "not-found");
			problema(reemplazarSeccion(deOtra, seccionA, Map.of("name", "Intrusa")), 404, "not-found");
			problema(borrarSeccion(deOtra, seccionA), 404, "not-found");
			problema(crearNodo(deOtra, seccionA, Map.of("title", "Intruso")), 404, "not-found");
			problema(reemplazarNodo(deOtra, nodoA, Map.of("sectionId", seccionA)), 404, "not-found");
			problema(borrarNodo(deOtra, nodoA), 404, "not-found");
		}

		// Ids de A en el cuerpo de un pedido de B.
		problema(reemplazarSeccion(deB.docente(), seccionB, Map.of("name", "Unidad B", "rule", y(nodo(nodoA)))), 400,
				"validation-error");
		problema(reemplazarSeccion(deB.docente(), seccionB, Map.of("name", "Unidad B", "rule", y(seccionHoja(seccionA)))), 400,
				"validation-error");
		problema(crearNodo(deB.docente(), seccionB, Map.of("type", "CHALLENGE", "challengeId", desafioA)), 400,
				"validation-error");
		problema(reemplazarNodo(deB.docente(), nodoB, Map.of("sectionId", seccionA)), 400, "validation-error");
		problema(crearNodo(deB.docente(), seccionB, Map.of("sectionId", seccionA, "title", "Intruso")), 400,
				"validation-error");

		assertThat(jdbc.queryForObject("select count(*) from roadmap_section where roadmap_id = ?", Long.class,
				Camino.camino(jdbc, cohorteA))).isEqualTo(1);
		assertThat(jdbc.queryForObject("select name from roadmap_section where id = ?", String.class, seccionA))
				.isEqualTo("Unidad A");
		assertThat(jdbc.queryForObject("select count(*) from roadmap_node where id = ?", Long.class, nodoA)).isEqualTo(1);
	}
}
