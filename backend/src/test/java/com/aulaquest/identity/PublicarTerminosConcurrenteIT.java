package com.aulaquest.identity;

import java.util.List;
import java.util.Map;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.identity.PublicarTerminosIT.body;
import static com.aulaquest.identity.PublicarTerminosIT.publish;
import static com.aulaquest.identity.PublicarTerminosIT.save;
import static org.assertj.core.api.Assertions.assertThat;

/** Dos administradores publican a la vez: criterio 4. */
@IntegrationTest
class PublicarTerminosConcurrenteIT {

	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	PublicarTerminosConcurrenteIT(TestOrganizations organizations, JdbcTemplate jdbc,
			TransactionTemplate transaction) {
		this.organizations = organizations;
		this.jdbc = jdbc;
		this.transaction = transaction;
	}

	@Test
	void de_dos_publicaciones_a_la_vez_queda_una_y_la_otra_es_409() throws Exception {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);
		Map<String, Object> draft = body(save(admin, null, null, "Texto de prueba", null).expectStatus().isOk());
		Callable<Integer> publication = () -> publish(admin, draft, null).returnResult(Void.class).getStatus().value();
		ExecutorService threads = Executors.newFixedThreadPool(2);
		try {
			// Con la organización tomada los dos pedidos tienen que esperar. No bloquea a quien solo inserta filas
			// que la referencian, así que sin el bloqueo propio pasarían de largo.
			List<Future<Integer>> sent = transaction.execute(tx -> {
				jdbc.queryForList("select id from identity_organization where id = ? for no key update", escuela.id());
				List<Future<Integer>> pending = List.of(threads.submit(publication), threads.submit(publication));
				for (int i = 0; i < 200 && waiting() < 2; i++) {
					try {
						Thread.sleep(50);
					} catch (InterruptedException e) {
						throw new IllegalStateException(e);
					}
				}
				assertThat(waiting()).as("pedidos frenados").isGreaterThanOrEqualTo(2);
				assertThat(pending).noneMatch(Future::isDone);
				return pending;
			});

			assertThat(List.of(sent.get(0).get(30, TimeUnit.SECONDS), sent.get(1).get(30, TimeUnit.SECONDS)))
					.containsExactlyInAnyOrder(201, 409);
		} finally {
			threads.shutdownNow();
		}
		assertThat(jdbc.queryForObject("select count(*) from identity_terms_version where organization_id = ?",
				Integer.class, escuela.id())).isOne();
		assertThat(jdbc.queryForObject("select count(*) from identity_terms_acceptance where organization_id = ?",
				Integer.class, escuela.id())).isOne();
	}

	private int waiting() {
		return jdbc.queryForObject(
				"select count(*) from pg_stat_activity where datname = current_database() and wait_event_type = 'Lock'",
				Integer.class);
	}
}
