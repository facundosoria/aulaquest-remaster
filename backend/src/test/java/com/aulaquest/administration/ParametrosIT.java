package com.aulaquest.administration;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.aulaquest.administration.spi.ParameterKeys;
import com.aulaquest.administration.spi.Parameters;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Parámetros de la organización, por HTTP real y contra PostgreSQL. Cada test crea su organización. */
@IntegrationTest
class ParametrosIT {

	private static final String PARAMETERS = "/api/v1/administration/parameters";
	private static final String PROBLEM = "urn:aulaquest:problem:";

	private final TestOrganizations organizations;
	private final Parameters parameters;

	@Autowired
	ParametrosIT(TestOrganizations organizations, Parameters parameters) {
		this.organizations = organizations;
		this.parameters = parameters;
	}

	/** Criterio 1. */
	@Test
	void una_organizacion_nueva_ve_todo_el_catalogo_con_los_valores_de_fabrica() {
		TestOrganization escuela = organizations.create();

		List<Map<String, Object>> catalog = list(escuela.as(Role.ADMIN), "");

		assertThat(catalog).extracting(p -> p.get("key")).containsExactly(
				"PAR-01", "PAR-02", "PAR-03", "PAR-04", "PAR-05", "PAR-06", "PAR-07", "PAR-08", "PAR-09", "PAR-10",
				"PAR-11", "PAR-12", "PAR-13", "PAR-14", "PAR-15", "PAR-16", "PAR-17", "PAR-18", "PAR-19", "PAR-20",
				"PAR-22", "PAR-24", "PAR-26", "PAR-27");
		assertThat(catalog).allSatisfy(p -> {
			assertThat(p.get("version")).isEqualTo(1);
			assertThat(p.get("updatedAt")).isNull();
			assertThat(p.get("editable")).isEqualTo(p.get("scope").equals("ORGANIZATION"));
		});
		assertThat(catalog).filteredOn(p -> p.get("scope").equals("PLATFORM")).extracting(p -> p.get("key"))
				.containsExactly("PAR-10", "PAR-11", "PAR-24", "PAR-27");
		Map<String, Object> retries = catalog.get(12);
		assertThat(retries).containsEntry("key", "PAR-13").containsEntry("value", 3).containsEntry("kind", "COURSE")
				.containsEntry("valueType", "INTEGER").containsEntry("name", "Máximo de reintentos");
		assertThat(catalog.get(8).get("value")).isEqualTo(Map.of("level_1", 0, "level_2", 250, "level_3", 600,
				"level_4", 1100, "level_5", 1800, "level_6", 2800, "level_7", 4200, "level_8", 6000, "level_9", 8500,
				"level_10", 12000));
	}

	/** Si la migración siembra un valor de fábrica que rompe su propia regla, no se podría volver a él. */
	@Test
	void cada_valor_de_fabrica_cumple_su_propia_regla() {
		RestTestClient admin = organizations.create().as(Role.ADMIN);

		for (Map<String, Object> parameter : list(admin, "")) {
			admin.post().uri(PARAMETERS + "/{key}/validate", parameter.get("key"))
					.contentType(MediaType.APPLICATION_JSON).body(Map.of("value", parameter.get("value")))
					.exchange()
					.expectStatus().isOk()
					.expectBody().jsonPath("$.valid").isEqualTo(true);
		}
	}

	/** Criterios 2, 3 y 4. */
	@Test
	void cambiar_ver_el_historial_y_volver_a_fabrica() {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);
		String adminId = escuela.user(Role.ADMIN).id().toString();

		Map<String, Object> changed = change(admin, "PAR-13", 5, "Más intentos para el primer año")
				.expectStatus().isOk()
				.expectBody(new ParameterizedTypeReference<Map<String, Object>>() { })
				.returnResult().getResponseBody();
		assertThat(changed).containsEntry("value", 5).containsEntry("version", 2).containsEntry("updatedBy", adminId);
		get(admin, "PAR-13").expectStatus().isOk().expectBody()
				.jsonPath("$.value").isEqualTo(5).jsonPath("$.version").isEqualTo(2);

		history(admin, "PAR-13").expectStatus().isOk().expectBody()
				.jsonPath("$.totalItems").isEqualTo(2)
				.jsonPath("$.items.length()").isEqualTo(2)
				.jsonPath("$.items[0].version").isEqualTo(2)
				.jsonPath("$.items[0].value").isEqualTo(5)
				.jsonPath("$.items[0].previousValue").isEqualTo(3)
				.jsonPath("$.items[0].reason").isEqualTo("Más intentos para el primer año")
				.jsonPath("$.items[0].changedBy").isEqualTo(adminId)
				// La misma hora que dijo la respuesta: la base guarda microsegundos.
				.jsonPath("$.items[0].changedAt").isEqualTo(changed.get("updatedAt"))
				.jsonPath("$.items[1].version").isEqualTo(1)
				.jsonPath("$.items[1].value").isEqualTo(3)
				.jsonPath("$.items[1].previousValue").doesNotExist();

		admin.delete().uri(PARAMETERS + "/PAR-13").exchange()
				.expectStatus().isOk()
				.expectBody().jsonPath("$.value").isEqualTo(3).jsonPath("$.version").isEqualTo(3);
		history(admin, "PAR-13").expectStatus().isOk().expectBody()
				.jsonPath("$.totalItems").isEqualTo(3)
				.jsonPath("$.items[0].version").isEqualTo(3)
				.jsonPath("$.items[0].value").isEqualTo(3)
				.jsonPath("$.items[0].previousValue").isEqualTo(5)
				.jsonPath("$.items[0].reason").isEqualTo("OVERRIDE_REMOVED");

		admin.delete().uri(PARAMETERS + "/PAR-13").exchange()
				.expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "conflict");
		// Sin motivo se guarda vacío, y el mismo valor otra vez también es una versión.
		change(admin, "PAR-13", 3, null).expectStatus().isOk().expectBody().jsonPath("$.version").isEqualTo(4);
		change(admin, "PAR-13", 3, null).expectStatus().isOk().expectBody().jsonPath("$.version").isEqualTo(5);
		history(admin, "PAR-13").expectStatus().isOk().expectBody().jsonPath("$.items[0].reason").isEqualTo("");
	}

	@Test
	void sin_cambios_el_historial_es_solo_el_valor_de_fabrica_y_se_pagina() {
		RestTestClient admin = organizations.create().as(Role.ADMIN);
		history(admin, "PAR-04").expectStatus().isOk().expectBody()
				.jsonPath("$.totalItems").isEqualTo(1).jsonPath("$.items[0].version").isEqualTo(1);

		for (int value = 10; value <= 12; value++) {
			change(admin, "PAR-04", value, null).expectStatus().isOk();
		}
		admin.get().uri(PARAMETERS + "/PAR-04/history?page=0&size=2").exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.totalItems").isEqualTo(4)
				.jsonPath("$.items[*].version").isEqualTo(List.of(4, 3));
		admin.get().uri(PARAMETERS + "/PAR-04/history?page=1&size=2").exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.items[*].version").isEqualTo(List.of(2, 1));
		admin.get().uri(PARAMETERS + "/PAR-04/history?page=2&size=2").exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.items.length()").isEqualTo(0);
		// La página más alta cuya última fila cabe en un int, y la que encontró la revisión (era un 500).
		admin.get().uri(PARAMETERS + "/PAR-04/history?page=21474835&size=100").exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.items.length()").isEqualTo(0);
		admin.get().uri(PARAMETERS + "/PAR-04/history?page=21474837&size=100").exchange().expectStatus().isBadRequest()
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "validation-error");
	}

	/** Criterio 5. */
	@Test
	void un_parametro_de_la_plataforma_no_se_cambia_desde_una_organizacion() {
		RestTestClient admin = organizations.create().as(Role.ADMIN);

		change(admin, "PAR-24", 60, "más tiempo").expectStatus().isForbidden()
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "forbidden");
		admin.delete().uri(PARAMETERS + "/PAR-24").exchange().expectStatus().isForbidden();
		get(admin, "PAR-24").expectStatus().isOk().expectBody()
				.jsonPath("$.value").isEqualTo(30).jsonPath("$.version").isEqualTo(1).jsonPath("$.editable").isEqualTo(false);
	}

	/** Criterio 6. */
	@Test
	void un_valor_que_rompe_la_regla_responde_400_con_el_detalle_y_no_cambia_nada() {
		RestTestClient admin = organizations.create().as(Role.ADMIN);

		rejected(admin, "PAR-09", Map.of("level_1", 0, "level_2", 500, "level_3", 300), "value",
				"La XP tiene que crecer de un nivel al siguiente.");
		rejected(admin, "PAR-12", Map.of("initial_lives", 4, "max_lives", 3), "value",
				"Las vidas iniciales no pueden ser más que el máximo.");
		rejected(admin, "PAR-04", 120, "value", "Tiene que estar entre 0 y 100.");
		rejected(admin, "PAR-13", "cinco", "value", "Tiene que ser un número entero.");
		change(admin, "PAR-13", 5, "x".repeat(501)).expectStatus().isBadRequest()
				.expectBody().jsonPath("$.errors[0].field").isEqualTo("reason");

		for (String key : List.of("PAR-09", "PAR-12", "PAR-04", "PAR-13")) {
			get(admin, key).expectStatus().isOk().expectBody().jsonPath("$.version").isEqualTo(1);
		}
	}

	/** Criterio 7. */
	@Test
	void validar_no_guarda_nada() {
		RestTestClient admin = organizations.create().as(Role.ADMIN);

		validate(admin, "PAR-12", Map.of("initial_lives", 2, "max_lives", 5)).expectStatus().isOk().expectBody()
				.jsonPath("$.valid").isEqualTo(true).jsonPath("$.errors.length()").isEqualTo(0);
		validate(admin, "PAR-12", Map.of("initial_lives", 2, "max_lives", 11)).expectStatus().isOk().expectBody()
				.jsonPath("$.valid").isEqualTo(false)
				.jsonPath("$.errors[0].field").isEqualTo("value.max_lives")
				.jsonPath("$.errors[0].message").isEqualTo("Tiene que estar entre 0 y 10.");
		get(admin, "PAR-12").expectStatus().isOk().expectBody().jsonPath("$.version").isEqualTo(1);
	}

	/** Criterio 8. {@code PAR-23} salió del catálogo. */
	@Test
	void una_clave_que_no_existe_responde_404() {
		RestTestClient admin = organizations.create().as(Role.ADMIN);

		for (String key : List.of("PAR-99", "PAR-23", "SYS-01")) {
			get(admin, key).expectStatus().isNotFound().expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "not-found");
			change(admin, key, 1, null).expectStatus().isNotFound();
			validate(admin, key, 1).expectStatus().isNotFound();
			admin.delete().uri(PARAMETERS + "/{key}", key).exchange().expectStatus().isNotFound();
			history(admin, key).expectStatus().isNotFound();
		}
	}

	/** Criterio 9. */
	@Test
	void los_valores_por_defecto_de_curso_son_solo_los_de_curso_con_su_valor_vigente() {
		RestTestClient admin = organizations.create().as(Role.ADMIN);
		change(admin, "PAR-13", 7, null).expectStatus().isOk();
		change(admin, "PAR-06", 999, null).expectStatus().isOk();

		List<Map<String, Object>> defaults = admin.get().uri(PARAMETERS + "/course-defaults").exchange()
				.expectStatus().isOk().expectBody(new ParameterizedTypeReference<List<Map<String, Object>>>() { })
				.returnResult().getResponseBody();

		assertThat(defaults).extracting(p -> p.get("key")).containsExactly("PAR-01", "PAR-02", "PAR-03", "PAR-04",
				"PAR-05", "PAR-08", "PAR-09", "PAR-12", "PAR-13", "PAR-19", "PAR-20");
		assertThat(defaults).filteredOn(p -> p.get("key").equals("PAR-13")).extracting(p -> p.get("value")).containsExactly(7);
		assertThat(list(admin, "?kind=SYSTEM")).extracting(p -> p.get("kind")).containsOnly("SYSTEM");
	}

	/** Criterios 10 y 11. */
	@Test
	void el_docente_ve_y_no_cambia_y_el_alumno_y_el_gestor_no_ven() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);

		docente.get().uri(PARAMETERS).exchange().expectStatus().isOk();
		docente.get().uri(PARAMETERS + "/course-defaults").exchange().expectStatus().isOk();
		get(docente, "PAR-13").expectStatus().isOk();
		validate(docente, "PAR-13", 4).expectStatus().isOk();
		change(docente, "PAR-13", 5, null).expectStatus().isForbidden();
		docente.delete().uri(PARAMETERS + "/PAR-13").exchange().expectStatus().isForbidden();
		history(docente, "PAR-13").expectStatus().isForbidden();

		for (Role role : List.of(Role.STUDENT, Role.GESTOR)) {
			escuela.as(role).get().uri(PARAMETERS).exchange().expectStatus().isForbidden()
					.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "forbidden");
			escuela.as(role).get().uri(PARAMETERS + "/course-defaults").exchange().expectStatus().isForbidden();
		}
		docente.get().uri("/api/v1/auth/me").exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.permissions[?(@ =~ /administration\\..*/)]").isEqualTo(List.of("administration.parameters.read"));
		escuela.as(Role.ADMIN).get().uri("/api/v1/auth/me").exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.permissions[?(@ =~ /administration\\.parameters.*/)]")
				.isEqualTo(List.of("administration.parameters.read", "administration.parameters.write"));
	}

	/** Criterios 16 y 17: por la API y por el puerto que usan los demás módulos. */
	@Test
	void cada_organizacion_ve_su_valor_vigente_por_la_api_y_por_el_puerto() {
		TestOrganization a = organizations.create();
		TestOrganization b = organizations.create();
		change(a.as(Role.ADMIN), "PAR-13", 5, null).expectStatus().isOk();
		change(a.as(Role.ADMIN), "PAR-12", Map.of("initial_lives", 2, "max_lives", 4), null).expectStatus().isOk();
		change(a.as(Role.ADMIN), "PAR-26", List.of("escuela.test"), null).expectStatus().isOk();

		get(b.as(Role.ADMIN), "PAR-13").expectStatus().isOk().expectBody()
				.jsonPath("$.value").isEqualTo(3).jsonPath("$.version").isEqualTo(1);

		assertThat(TenantScope.call(a.id(), () -> parameters.effective(ParameterKeys.MAX_RETRIES, Integer.class))).isEqualTo(5);
		assertThat(TenantScope.call(b.id(), () -> parameters.effective(ParameterKeys.MAX_RETRIES, Integer.class))).isEqualTo(3);
		assertThat(TenantScope.call(a.id(), () -> parameters.effective(ParameterKeys.MAX_RETRIES, Long.class))).isEqualTo(5L);
		assertThat(TenantScope.call(a.id(), () -> parameters.effective(ParameterKeys.LIVES, Map.class)))
				.isEqualTo(Map.of("initial_lives", 2, "max_lives", 4));
		assertThat(TenantScope.call(a.id(), () -> parameters.effective(ParameterKeys.EMAIL_DOMAINS, List.class)))
				.isEqualTo(List.of("escuela.test"));
		assertThat(TenantScope.call(b.id(), () -> parameters.effective(ParameterKeys.EMAIL_DOMAINS, List.class))).isEqualTo(List.of());
		assertThat(TenantScope.call(a.id(), () -> parameters.effective(ParameterKeys.RECALIBRATION, String.class))).isEqualTo("mensual");
		assertThat(TenantScope.call(a.id(), () -> parameters.courseDefaults())).containsEntry("PAR-13", 5).hasSize(11);

		assertThatThrownBy(() -> TenantScope.call(a.id(), () -> parameters.effective(ParameterKeys.MAX_RETRIES, String.class)))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> TenantScope.call(a.id(), () -> parameters.effective(ParameterKeys.LIVES, Integer.class)))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> TenantScope.call(a.id(), () -> parameters.effective("PAR-99", Integer.class)))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> parameters.effective(ParameterKeys.MAX_RETRIES, Integer.class))
				.isInstanceOf(IllegalStateException.class);
	}

	/** Criterio 18: el primer cambio (sin fila que bloquear) y los siguientes, de a varios a la vez. */
	@Test
	void cambios_a_la_vez_dejan_versiones_distintas_y_seguidas_o_un_409() throws Exception {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);

		List<Integer> first = concurrently(admin, 4, 10);
		List<Integer> next = concurrently(admin, 4, 20);

		assertThat(first).isSubsetOf(200, 409).contains(200);
		// Con la fila ya creada, quedan bloqueados uno detrás del otro: pasan todos.
		assertThat(next).containsOnly(200);
		long accepted = first.stream().filter(status -> status == 200).count() + next.stream().filter(status -> status == 200).count();
		List<Integer> versions = admin.get().uri(PARAMETERS + "/PAR-04/history?size=100").exchange()
				.expectStatus().isOk()
				.expectBody(History.class)
				.returnResult().getResponseBody().items().stream().map(History.Item::version).toList();
		List<Integer> expected = new ArrayList<>();
		for (int version = (int) accepted + 1; version >= 1; version--) {
			expected.add(version);
		}
		assertThat(versions).isEqualTo(expected);
	}

	private record History(List<Item> items) {

		private record Item(int version) {
		}
	}

	private static List<Integer> concurrently(RestTestClient admin, int requests, int baseValue) throws Exception {
		ExecutorService pool = Executors.newFixedThreadPool(requests);
		try {
			CountDownLatch start = new CountDownLatch(1);
			List<Future<Integer>> results = new ArrayList<>();
			for (int i = 0; i < requests; i++) {
				int value = baseValue + i;
				Callable<Integer> put = () -> {
					start.await();
					return change(admin, "PAR-04", value, null).returnResult(String.class).getStatus().value();
				};
				results.add(pool.submit(put));
			}
			start.countDown();
			List<Integer> statuses = new ArrayList<>();
			for (Future<Integer> result : results) {
				statuses.add(result.get());
			}
			return statuses;
		} finally {
			pool.shutdownNow();
		}
	}

	private static List<Map<String, Object>> list(RestTestClient client, String query) {
		return client.get().uri(PARAMETERS + query).exchange()
				.expectStatus().isOk()
				.expectBody(new ParameterizedTypeReference<List<Map<String, Object>>>() { })
				.returnResult().getResponseBody();
	}

	private static RestTestClient.ResponseSpec get(RestTestClient client, String key) {
		return client.get().uri(PARAMETERS + "/{key}", key).exchange();
	}

	private static RestTestClient.ResponseSpec history(RestTestClient client, String key) {
		return client.get().uri(PARAMETERS + "/{key}/history", key).exchange();
	}

	private static RestTestClient.ResponseSpec change(RestTestClient client, String key, Object value, String reason) {
		Map<String, Object> body = new java.util.HashMap<>();
		body.put("value", value);
		body.put("reason", reason);
		return client.put().uri(PARAMETERS + "/{key}", key).contentType(MediaType.APPLICATION_JSON).body(body).exchange();
	}

	private static RestTestClient.ResponseSpec validate(RestTestClient client, String key, Object value) {
		return client.post().uri(PARAMETERS + "/{key}/validate", key)
				.contentType(MediaType.APPLICATION_JSON).body(Map.of("value", value)).exchange();
	}

	private static void rejected(RestTestClient admin, String key, Object value, String field, String message) {
		change(admin, key, value, "prueba").expectStatus().isBadRequest().expectBody()
				.jsonPath("$.type").isEqualTo(PROBLEM + "validation-error")
				.jsonPath("$.errors[?(@.field == '" + field + "')].message").isEqualTo(List.of(message));
	}
}
