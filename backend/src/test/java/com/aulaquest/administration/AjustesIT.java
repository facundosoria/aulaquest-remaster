package com.aulaquest.administration;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.administration.spi.SettingsView;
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

/** Ajustes de la organización, por HTTP real y contra PostgreSQL. */
@IntegrationTest
class AjustesIT {

	private static final String SETTINGS = "/api/v1/administration/settings";
	private static final String PROBLEM = "urn:aulaquest:problem:";
	private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 13, 'I', 'H', 'D', 'R'};

	private final TestOrganizations organizations;
	private final OrganizationSettings settings;
	private final RestTestClient http;

	@Autowired
	AjustesIT(TestOrganizations organizations, OrganizationSettings settings, RestTestClient http) {
		this.organizations = organizations;
		this.settings = settings;
		this.http = http;
	}

	/** Criterio 12. */
	@Test
	void cualquier_usuario_con_sesion_lee_los_ocho_ajustes() {
		TestOrganization escuela = organizations.create();

		for (Role role : Role.values()) {
			List<Map<String, Object>> all = list(escuela.as(role));
			assertThat(all).extracting(s -> s.get("key"))
					.containsExactly("SYS-01", "SYS-02", "SYS-03", "SYS-04", "SYS-05", "SYS-07", "SYS-08", "SYS-09");
			assertThat(all).allSatisfy(s -> assertThat(s.get("version")).isEqualTo(1));
			assertThat(all.get(0)).containsEntry("value", "es").containsEntry("name", "Idioma");
			assertThat(all.get(4).get("value")).isEqualTo(Map.of("min_days", 7, "default_days", 30, "max_days", 180));
			assertThat(all.get(5)).containsEntry("value", null);
		}
	}

	@Test
	void sin_sesion_no_se_leen() {
		http.get().uri(SETTINGS).exchange().expectStatus().isUnauthorized();
	}

	/** Criterio 13. */
	@Test
	void el_formato_de_fecha_tiene_que_llevar_dia_mes_y_anio() {
		RestTestClient admin = organizations.create().as(Role.ADMIN);

		change(admin, "SYS-03", "yyyy-MM-dd").expectStatus().isOk().expectBody()
				.jsonPath("$.value").isEqualTo("yyyy-MM-dd").jsonPath("$.version").isEqualTo(2)
				.jsonPath("$.updatedAt").isNotEmpty();
		change(admin, "SYS-03", "HH:mm").expectStatus().isBadRequest().expectBody()
				.jsonPath("$.type").isEqualTo(PROBLEM + "validation-error")
				.jsonPath("$.errors[0].field").isEqualTo("value");
		change(admin, "SYS-03", "dd/MM/yyyy").expectStatus().isOk().expectBody().jsonPath("$.version").isEqualTo(3);
		assertThat(list(admin).get(2)).containsEntry("value", "dd/MM/yyyy").containsEntry("version", 3);
	}

	/** Criterio 14. */
	@Test
	void el_logo_tiene_que_ser_una_imagen_segura_y_null_lo_borra() {
		RestTestClient admin = organizations.create().as(Role.ADMIN);
		String svgWithScript = dataUrl("svg+xml", "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>"
				.getBytes(StandardCharsets.UTF_8));
		String fakePng = dataUrl("png", "<svg/>".getBytes(StandardCharsets.UTF_8));
		String png = dataUrl("png", PNG);

		change(admin, "SYS-07", svgWithScript).expectStatus().isBadRequest();
		change(admin, "SYS-07", fakePng).expectStatus().isBadRequest();
		change(admin, "SYS-07", png).expectStatus().isOk().expectBody()
				.jsonPath("$.value").isEqualTo(png).jsonPath("$.version").isEqualTo(2);
		change(admin, "SYS-07", null).expectStatus().isOk().expectBody()
				.jsonPath("$.value").doesNotExist().jsonPath("$.version").isEqualTo(3);
		assertThat(list(admin).get(5)).containsEntry("value", null).containsEntry("version", 3);
		// Un ajuste que no admite null lo rechaza.
		change(admin, "SYS-01", null).expectStatus().isBadRequest();
	}

	/** Criterio 15. */
	@Test
	void solo_el_administrador_cambia_los_ajustes() {
		TestOrganization escuela = organizations.create();

		for (Role role : List.of(Role.PROFESSOR, Role.GESTOR, Role.STUDENT)) {
			change(escuela.as(role), "SYS-01", "en").expectStatus().isForbidden()
					.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "forbidden");
		}
		assertThat(list(escuela.as(Role.ADMIN)).get(0)).containsEntry("value", "es").containsEntry("version", 1);
	}

	@Test
	void un_ajuste_que_no_existe_responde_404() {
		RestTestClient admin = organizations.create().as(Role.ADMIN);
		for (String key : List.of("SYS-06", "SYS-99", "PAR-13")) {
			change(admin, key, "x").expectStatus().isNotFound().expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "not-found");
		}
	}

	/** Cada organización ve los suyos, por la API y por el puerto que usan los demás módulos. */
	@Test
	void cada_organizacion_ve_sus_ajustes_por_la_api_y_por_el_puerto() {
		TestOrganization a = organizations.create();
		TestOrganization b = organizations.create();
		change(a.as(Role.ADMIN), "SYS-01", "pt").expectStatus().isOk();
		change(a.as(Role.ADMIN), "SYS-05", Map.of("min_days", 1, "default_days", 15, "max_days", 366)).expectStatus().isOk();

		assertThat(list(b.as(Role.STUDENT)).get(0)).containsEntry("value", "es");
		assertThat(TenantScope.call(a.id(), settings::current)).isEqualTo(new SettingsView("pt", "America/Argentina/Cordoba",
				"dd/MM/yyyy HH:mm", "es-AR", new SettingsView.ReportLimits(1, 15, 366), "donut"));
		assertThat(TenantScope.call(b.id(), settings::current).language()).isEqualTo("es");
		assertThatThrownBy(settings::current).isInstanceOf(IllegalStateException.class);
	}

	/** Con la fila ya creada, varios cambios a la vez se bloquean uno detrás del otro: ninguno se pierde. */
	@Test
	void cambios_a_la_vez_suben_la_version_de_a_uno() throws Exception {
		RestTestClient admin = organizations.create().as(Role.ADMIN);
		change(admin, "SYS-09", "bar").expectStatus().isOk().expectBody().jsonPath("$.version").isEqualTo(2);
		List<String> charts = List.of("donut", "bar", "bar-horizontal", "table", "donut", "bar", "bar-horizontal", "table");

		ExecutorService pool = Executors.newFixedThreadPool(charts.size());
		List<Integer> statuses = new ArrayList<>();
		try {
			CountDownLatch start = new CountDownLatch(1);
			List<Future<Integer>> results = new ArrayList<>();
			for (String chart : charts) {
				Callable<Integer> put = () -> {
					start.await();
					return change(admin, "SYS-09", chart).returnResult(String.class).getStatus().value();
				};
				results.add(pool.submit(put));
			}
			start.countDown();
			for (Future<Integer> result : results) {
				statuses.add(result.get());
			}
		} finally {
			pool.shutdownNow();
		}

		assertThat(statuses).containsOnly(200);
		assertThat(list(admin).get(7)).containsEntry("key", "SYS-09").containsEntry("version", 2 + charts.size());
	}

	private static List<Map<String, Object>> list(RestTestClient client) {
		return client.get().uri(SETTINGS).exchange()
				.expectStatus().isOk()
				.expectBody(new ParameterizedTypeReference<List<Map<String, Object>>>() { })
				.returnResult().getResponseBody();
	}

	private static RestTestClient.ResponseSpec change(RestTestClient client, String key, Object value) {
		Map<String, Object> body = new HashMap<>();
		body.put("value", value);
		return client.put().uri(SETTINGS + "/{key}", key).contentType(MediaType.APPLICATION_JSON).body(body).exchange();
	}

	private static String dataUrl(String subtype, byte[] content) {
		return "data:image/" + subtype + ";base64," + Base64.getEncoder().encodeToString(content);
	}
}
