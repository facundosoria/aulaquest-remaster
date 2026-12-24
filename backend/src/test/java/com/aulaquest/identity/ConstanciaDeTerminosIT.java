package com.aulaquest.identity;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.aulaquest.identity.application.IdentityHousekeeping;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.identity.AceptarTerminosIT.accept;
import static com.aulaquest.identity.PublicarTerminosIT.VERSIONS;
import static com.aulaquest.identity.PublicarTerminosIT.body;
import static com.aulaquest.identity.PublicarTerminosIT.publish;
import static com.aulaquest.identity.PublicarTerminosIT.save;
import static org.assertj.core.api.Assertions.assertThat;

/** La constancia queda y el administrador ve cuántos aceptaron: criterios 17 y 18. */
@IntegrationTest
class ConstanciaDeTerminosIT {

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;
	private final IdentityHousekeeping housekeeping;

	@Autowired
	ConstanciaDeTerminosIT(RestTestClient http, TestOrganizations organizations, JdbcTemplate jdbc,
			IdentityHousekeeping housekeeping) {
		this.http = http;
		this.organizations = organizations;
		this.jdbc = jdbc;
		this.housekeeping = housekeeping;
	}

	@Test
	void dar_de_baja_y_la_limpieza_no_borran_nada_y_cada_uno_ve_lo_suyo() {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		publishText(admin, "Texto de prueba uno", null);
		accept(docente, 1).expectStatus().isNoContent();
		publishText(admin, "Texto de prueba dos", "Cambia el dos");
		accept(docente, 2).expectStatus().isNoContent();

		assertThat(own(docente)).extracting(item -> item.get("version")).containsExactly(2, 1);
		assertThat(own(docente)).allSatisfy(item -> assertThat(item).containsKey("acceptedAt").hasSize(2));
		assertThat(own(escuela.as(Role.STUDENT))).isEmpty();
		// Cada uno puede leer el texto que aceptó.
		assertThat(body(http.get().uri("/api/v1/auth/terms/1?organization={slug}", escuela.slug()).exchange()))
				.containsEntry("content", "Texto de prueba uno");

		admin.post().uri("/api/v1/accounts/{id}/deactivation", escuela.user(Role.PROFESSOR).id())
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("currentPassword", escuela.user(Role.ADMIN).password(), "email",
						escuela.user(Role.PROFESSOR).email()))
				.exchange().expectStatus().isNoContent();
		housekeeping.purge(Instant.now().plus(Duration.ofDays(400)));

		assertThat(jdbc.queryForObject("select count(*) from identity_terms_acceptance where account_id = ?",
				Integer.class, escuela.user(Role.PROFESSOR).id())).isEqualTo(2);
		assertThat(jdbc.queryForObject("select count(*) from identity_terms_version where organization_id = ?",
				Integer.class, escuela.id())).isEqualTo(2);
	}

	@Test
	void se_cuentan_las_cuentas_activadas_que_aceptaron_esa_o_una_posterior() {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);
		publishText(admin, "Texto de prueba uno", null);
		accept(escuela.as(Role.PROFESSOR), 1).expectStatus().isNoContent();
		accept(escuela.as(Role.GESTOR), 1).expectStatus().isNoContent();
		accept(escuela.as(Role.STUDENT), 1).expectStatus().isNoContent();
		publishText(admin, "Texto de prueba dos", "Cambia el dos");
		accept(escuela.as(Role.PROFESSOR), 2).expectStatus().isNoContent();
		// El alumno queda sin curso: sigue activado. El gestor, suspendido: no cuenta.
		setStatus(escuela, Role.STUDENT, "PENDING_COURSE");
		setStatus(escuela, Role.GESTOR, "SUSPENDED");
		// Una pendiente tampoco cuenta.
		admin.post().uri("/api/v1/accounts/invitations").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("email", "pendiente@" + escuela.slug() + ".test", "firstNames", "Persona", "lastNames",
						"Pendiente", "role", "STUDENT"))
				.exchange().expectStatus().isCreated();

		List<Map<String, Object>> versions = items(admin.get().uri(VERSIONS).exchange().expectStatus().isOk());

		// Activadas: administrador, docente y alumno.
		assertThat(versions).extracting(v -> v.get("version") + " " + v.get("accepted") + " " + v.get("missing"))
				.containsExactly("2 2 1", "1 3 0");
		assertThat(versions.getFirst()).containsEntry("publishedBy", escuela.user(Role.ADMIN).id().toString())
				.containsKeys("publishedAt", "requiredFrom").doesNotContainKey("content");
		for (Role role : List.of(Role.PROFESSOR, Role.STUDENT)) {
			escuela.as(role).get().uri(VERSIONS).exchange().expectStatus().isForbidden();
		}
		assertThat(items(organizations.create().as(Role.ADMIN).get().uri(VERSIONS).exchange().expectStatus().isOk()))
				.isEmpty();
	}

	private void setStatus(TestOrganization organization, Role role, String status) {
		jdbc.update("update identity_account set status = ? where id = ?", status, organization.user(role).id());
	}

	private static void publishText(RestTestClient admin, String content, String summary) {
		publish(admin, body(save(admin, null, null, content, summary).expectStatus().isOk()), null)
				.expectStatus().isCreated();
	}

	private static List<Map<String, Object>> own(RestTestClient client) {
		return items(client.get().uri("/api/v1/auth/terms/acceptances").exchange().expectStatus().isOk());
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> items(RestTestClient.ResponseSpec response) {
		return (List<Map<String, Object>>) body(response).get("items");
	}
}
