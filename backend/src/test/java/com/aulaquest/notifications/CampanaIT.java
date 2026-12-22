package com.aulaquest.notifications;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.notifications.application.Inbox;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/** Criterios 1 a 4: la campana de una cuenta, su contador, marcar leído y los topes de la página. */
@IntegrationTest
class CampanaIT {

	private static final String BASE = "/api/v1/notifications";
	private static final String PROBLEM = "urn:aulaquest:problem:";

	private final TestOrganizations organizations;
	private final Avisos avisos;
	private final RestTestClient http;
	private final JdbcTemplate jdbc;

	@Autowired
	CampanaIT(TestOrganizations organizations, Inbox inbox, JdbcTemplate jdbc, RestTestClient http) {
		this.organizations = organizations;
		this.avisos = new Avisos(inbox, jdbc);
		this.http = http;
		this.jdbc = jdbc;
	}

	/** Criterio 1. */
	@Test
	void la_campana_da_los_avisos_del_mas_nuevo_al_mas_viejo_y_cuenta_los_que_faltan_leer() {
		TestOrganization escuela = organizations.create();
		UUID alumno = escuela.user(Role.STUDENT).id();
		UUID viejo = avisos.sembrar(escuela, alumno, "Viejo", Duration.ofHours(3));
		UUID medio = avisos.sembrar(escuela, alumno, "Medio", Duration.ofHours(2));
		UUID nuevo = avisos.sembrar(escuela, alumno, "Nuevo", Duration.ofHours(1));
		avisos.leerHace(medio, Duration.ofMinutes(5));
		RestTestClient cliente = escuela.as(Role.STUDENT);

		cliente.get().uri(BASE).exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.items.length()").isEqualTo(3)
				.jsonPath("$.items[0].id").isEqualTo(nuevo.toString())
				.jsonPath("$.items[1].id").isEqualTo(medio.toString())
				.jsonPath("$.items[2].id").isEqualTo(viejo.toString())
				.jsonPath("$.totalItems").isEqualTo(3)
				.jsonPath("$.items[0].kind").isEqualTo("CHALLENGE_PUBLISHED")
				.jsonPath("$.items[0].category").isEqualTo("CHALLENGES")
				.jsonPath("$.items[0].title").isEqualTo("Nuevo desafío en Álgebra 2027: Nuevo")
				.jsonPath("$.items[0].readAt").isEmpty()
				.jsonPath("$.items[1].readAt").isNotEmpty();
		cliente.get().uri(BASE + "/unread-count").exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.count").isEqualTo(2);
		// Solo los no leídos.
		cliente.get().uri(BASE + "?unreadOnly=true").exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.items.length()").isEqualTo(2)
				.jsonPath("$.items[0].id").isEqualTo(nuevo.toString())
				.jsonPath("$.items[1].id").isEqualTo(viejo.toString());
		// Una página de a uno.
		cliente.get().uri(BASE + "?page=1&size=1").exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.items.length()").isEqualTo(1)
				.jsonPath("$.items[0].id").isEqualTo(medio.toString())
				.jsonPath("$.totalItems").isEqualTo(3);
		// El enlace del aviso es una ruta, no una dirección.
		assertThat(body(cliente.get().uri(BASE + "?size=1").exchange().expectStatus().isOk()).get("items").toString())
				.contains("link=/courses/").doesNotContain("http");
	}

	/**
	 * Criterio 2 con otra cuenta de la misma organización: 404 y sigue sin leer; sin sesión es 401. Lo de otra
	 * organización (404 con el id en la ruta, el contador y marcar todos) lo prueba {@code AislamientoCampanaIT}.
	 */
	@Test
	void un_aviso_de_otra_cuenta_es_404_y_sigue_sin_leer() {
		TestOrganization escuela = organizations.create();
		UUID alumno = escuela.user(Role.STUDENT).id();
		UUID aviso = avisos.sembrar(escuela, alumno, "Matrices", Duration.ofMinutes(1));

		// Otra cuenta de la misma organización.
		escuela.as(Role.PROFESSOR).post().uri(BASE + "/{id}/read", aviso).exchange().expectStatus().isNotFound()
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "not-found");
		// Un id que no existe.
		escuela.as(Role.STUDENT).post().uri(BASE + "/{id}/read", UUID.randomUUID()).exchange().expectStatus().isNotFound();
		assertThat(avisos.sinLeer(alumno)).isEqualTo(1);

		// Tampoco lo ve al listar.
		escuela.as(Role.PROFESSOR).get().uri(BASE).exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.items.length()").isEqualTo(0);

		// Sin sesión no hay campana.
		http.get().uri(BASE).exchange().expectStatus().isUnauthorized();
		http.post().uri(BASE + "/{id}/read", aviso).exchange().expectStatus().isUnauthorized();

		// Y el dueño sí lo marca.
		escuela.as(Role.STUDENT).post().uri(BASE + "/{id}/read", aviso).exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.readAt").isNotEmpty();
		assertThat(avisos.sinLeer(alumno)).isZero();
	}

	/** Marcar uno que ya estaba leído no cambia la hora de lectura. */
	@Test
	void marcar_un_aviso_ya_leido_no_cambia_su_hora_de_lectura() {
		TestOrganization escuela = organizations.create();
		UUID alumno = escuela.user(Role.STUDENT).id();
		UUID aviso = avisos.sembrar(escuela, alumno, "Matrices", Duration.ofMinutes(1));
		RestTestClient cliente = escuela.as(Role.STUDENT);

		String primera = (String) body(cliente.post().uri(BASE + "/{id}/read", aviso).exchange().expectStatus().isOk())
				.get("readAt");
		String segunda = (String) body(cliente.post().uri(BASE + "/{id}/read", aviso).exchange().expectStatus().isOk())
				.get("readAt");

		assertThat(primera).isNotNull().isEqualTo(segunda);
	}

	/** Criterio 3. */
	@Test
	void marcar_todos_deja_el_contador_en_cero_y_los_leidos_conservan_su_hora() {
		TestOrganization escuela = organizations.create();
		UUID alumno = escuela.user(Role.STUDENT).id();
		UUID otroAlumno = escuela.user(Role.PROFESSOR).id();
		UUID leido = avisos.sembrar(escuela, alumno, "Leído", Duration.ofDays(3));
		avisos.sembrar(escuela, alumno, "Uno", Duration.ofHours(2));
		avisos.sembrar(escuela, alumno, "Dos", Duration.ofHours(1));
		UUID ajeno = avisos.sembrar(escuela, otroAlumno, "De otra cuenta", Duration.ofHours(1));
		avisos.leerHace(leido, Duration.ofDays(2));
		Object horaDeLectura = jdbc.queryForObject("select read_at from notifications_notification where id = ?",
				java.sql.Timestamp.class, leido);
		RestTestClient cliente = escuela.as(Role.STUDENT);

		cliente.post().uri(BASE + "/read-all").exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.updated").isEqualTo(2);

		cliente.get().uri(BASE + "/unread-count").exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.count").isEqualTo(0);
		assertThat(jdbc.queryForObject("select read_at from notifications_notification where id = ?",
				java.sql.Timestamp.class, leido)).isEqualTo(horaDeLectura);
		assertThat(avisos.sinLeer(otroAlumno)).as("los de otra cuenta no se tocan").isEqualTo(1);
		assertThat(avisos.existe(ajeno)).isTrue();
		// Otra vez: no hay nada que cambiar.
		cliente.post().uri(BASE + "/read-all").exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.updated").isEqualTo(0);
	}

	/** Marcar todos pasa de una tanda: más de 500 sin leer quedan todos leídos. */
	@Test
	void marcar_todos_recorre_las_tandas_hasta_el_ultimo() {
		TestOrganization escuela = organizations.create();
		UUID alumno = escuela.user(Role.STUDENT).id();
		avisos.sembrar(escuela, alumno, "Uno", Duration.ofHours(1));
		jdbc.update("""
				insert into notifications_notification (id, organization_id, recipient_id, kind, reference_id, title, body,
				                                        created_at)
				select gen_random_uuid(), ?, ?, 'ATTEMPT_GRADED', gen_random_uuid(), 'x', 'y', now() from generate_series(1, 600)
				""", escuela.id(), alumno);
		assertThat(avisos.sinLeer(alumno)).isEqualTo(601);

		escuela.as(Role.STUDENT).post().uri(BASE + "/read-all").exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.updated").isEqualTo(601);

		assertThat(avisos.sinLeer(alumno)).isZero();
	}

	/** Criterio 4. */
	@Test
	void una_pagina_o_un_tamano_fuera_de_rango_es_400() {
		TestOrganization escuela = organizations.create();
		RestTestClient cliente = escuela.as(Role.STUDENT);

		for (String query : new String[] { "?size=101", "?page=-1", "?size=0", "?size=-5", "?page=abc", "?size=1.5",
				"?unreadOnly=quizas", "?page=2147483647&size=100" }) {
			cliente.get().uri(BASE + query).exchange().expectStatus().isBadRequest().expectBody()
					.jsonPath("$.type").isEqualTo(PROBLEM + "validation-error");
		}
		// El borde de arriba entra.
		cliente.get().uri(BASE + "?size=100").exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.size").isEqualTo(100);
		cliente.get().uri(BASE + "?page=0&size=1&unreadOnly=true").exchange().expectStatus().isOk();
	}

	private static Map<String, Object> body(RestTestClient.ResponseSpec response) {
		return response.expectBody(new ParameterizedTypeReference<Map<String, Object>>() { }).returnResult()
				.getResponseBody();
	}
}
