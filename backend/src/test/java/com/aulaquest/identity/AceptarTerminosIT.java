package com.aulaquest.identity;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.identity.PublicarTerminosIT.body;
import static com.aulaquest.identity.PublicarTerminosIT.publish;
import static com.aulaquest.identity.PublicarTerminosIT.save;
import static org.assertj.core.api.Assertions.assertThat;

/** Aceptar con la sesión abierta: criterio 11. */
@IntegrationTest
class AceptarTerminosIT {

	private static final String ACCEPTANCES = "/api/v1/auth/terms/acceptances";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	AceptarTerminosIT(RestTestClient http, TestOrganizations organizations, JdbcTemplate jdbc,
			TransactionTemplate transaction) {
		this.http = http;
		this.organizations = organizations;
		this.jdbc = jdbc;
		this.transaction = transaction;
	}

	@Test
	void se_acepta_la_vigente_una_sola_vez() {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);
		RestTestClient alumno = escuela.as(Role.STUDENT);
		// Sin texto no hay nada que aceptar.
		accept(alumno, 1).expectStatus().isEqualTo(409).expectBody()
				.jsonPath("$.type").isEqualTo("urn:aulaquest:problem:terms-outdated")
				.jsonPath("$.currentVersion").doesNotExist();
		publishText(admin, "Texto de prueba uno", null);
		publishText(admin, "Texto de prueba dos", "Cambia el dos");

		for (int old : new int[] { 0, 1, 3 }) {
			accept(alumno, old).expectStatus().isEqualTo(409).expectBody()
					.jsonPath("$.type").isEqualTo("urn:aulaquest:problem:terms-outdated")
					.jsonPath("$.currentVersion").isEqualTo(2);
		}
		assertThat(acceptances(escuela.user(Role.STUDENT).id())).isEmpty();
		alumno.post().uri(ACCEPTANCES).contentType(MediaType.APPLICATION_JSON).body(Map.of()).exchange()
				.expectStatus().isBadRequest();

		accept(alumno, 2).expectStatus().isNoContent();
		accept(alumno, 2).expectStatus().isNoContent();
		// Quien publicó ya la tiene: tampoco suma.
		accept(admin, 2).expectStatus().isNoContent();

		assertThat(acceptances(escuela.user(Role.STUDENT).id())).containsExactly("2 SESSION");
		assertThat(acceptances(escuela.user(Role.ADMIN).id())).containsExactly("1 PUBLICATION", "2 PUBLICATION");
		http.post().uri(ACCEPTANCES).contentType(MediaType.APPLICATION_JSON).body(Map.of("version", 2)).exchange()
				.expectStatus().isUnauthorized();
	}

	@Test
	void dos_aceptaciones_a_la_vez_dejan_una_constancia_y_las_dos_son_204() throws Exception {
		TestOrganization escuela = organizations.create();
		publishText(escuela.as(Role.ADMIN), "Texto de prueba", null);
		RestTestClient alumno = escuela.as(Role.STUDENT);
		UUID student = escuela.user(Role.STUDENT).id();
		Callable<Integer> acceptance = () -> accept(alumno, 1).returnResult(Void.class).getStatus().value();
		ExecutorService threads = Executors.newFixedThreadPool(2);
		try {
			// Con la versión tomada ninguno de los dos puede guardar (la constancia la referencia): los dos ya vieron que
			// no estaba, y al soltarla chocan contra la clave única.
			List<Future<Integer>> sent = transaction.execute(tx -> {
				jdbc.queryForList("select id from identity_terms_version where organization_id = ? for update",
						escuela.id());
				List<Future<Integer>> pending = List.of(threads.submit(acceptance), threads.submit(acceptance));
				for (int i = 0; i < 200 && waiting() < 2; i++) {
					try {
						Thread.sleep(50);
					} catch (InterruptedException e) {
						throw new IllegalStateException(e);
					}
				}
				assertThat(waiting()).as("pedidos frenados").isGreaterThanOrEqualTo(2);
				return pending;
			});

			assertThat(List.of(sent.get(0).get(30, TimeUnit.SECONDS), sent.get(1).get(30, TimeUnit.SECONDS)))
					.containsExactly(204, 204);
		} finally {
			threads.shutdownNow();
		}
		assertThat(acceptances(student)).containsExactly("1 SESSION");
	}

	private List<String> acceptances(UUID account) {
		return jdbc.queryForList(
				"select number || ' ' || step from identity_terms_acceptance where account_id = ? order by number",
				String.class, account);
	}

	private int waiting() {
		return jdbc.queryForObject(
				"select count(*) from pg_stat_activity where datname = current_database() and wait_event_type = 'Lock'",
				Integer.class);
	}

	private static void publishText(RestTestClient admin, String content, String summary) {
		publish(admin, body(save(admin, null, null, content, summary).expectStatus().isOk()), null)
				.expectStatus().isCreated();
	}

	static RestTestClient.ResponseSpec accept(RestTestClient client, int version) {
		return client.post().uri(ACCEPTANCES).contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("version", version)).exchange();
	}
}
