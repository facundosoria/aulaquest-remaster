package com.aulaquest.platform.api.error;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import com.aulaquest.testsupport.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/** Una conexión que se corta a mitad de una consulta, de verdad: la termina PostgreSQL. */
@IntegrationTest
class BaseCortadaIT {

	private static final String CORTAR = "SELECT pg_terminate_backend(pid) FROM pg_stat_activity "
			+ "WHERE datname = current_database() AND wait_event_type = 'Lock' AND query ILIKE '%identity_organization%'";

	private final RestTestClient http;
	private final DataSource dataSource;

	@Autowired
	BaseCortadaIT(RestTestClient http, DataSource dataSource) {
		this.http = http;
		this.dataSource = dataSource;
	}

	@Test
	void un_corte_a_mitad_de_una_consulta_de_un_controller_es_503() throws Exception {
		try (Connection locker = dataSource.getConnection(); Statement lock = locker.createStatement()) {
			locker.setAutoCommit(false);
			// La consulta del login queda esperando esta tabla, y ahí se le corta la conexión.
			lock.execute("LOCK TABLE identity_organization IN ACCESS EXCLUSIVE MODE");
			CompletableFuture<Void> response = CompletableFuture.runAsync(() -> http.post().uri("/api/v1/auth/login")
					.contentType(MediaType.APPLICATION_JSON)
					.body("{\"organization\":\"no-existe\",\"email\":\"a@b.test\",\"password\":\"x\"}")
					.exchange()
					.expectStatus().isEqualTo(503)
					.expectBody().jsonPath("$.type").isEqualTo("urn:aulaquest:problem:service-unavailable"));
			try {
				assertThat(terminate(lock)).as("se cortó la consulta que esperaba").isTrue();
			} finally {
				locker.rollback();
			}
			response.get(30, TimeUnit.SECONDS);
		}
	}

	private static boolean terminate(Statement statement) throws SQLException, InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (System.nanoTime() < deadline) {
			// pg_stat_activity se congela dentro de una transacción: hay que pedir que la relea.
			statement.execute("SELECT pg_stat_clear_snapshot()");
			try (ResultSet found = statement.executeQuery(CORTAR)) {
				if (found.next()) {
					return true;
				}
			}
			Thread.sleep(20);
		}
		return false;
	}
}
