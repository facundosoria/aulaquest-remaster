package com.aulaquest.administration;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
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
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La hora se toma después del bloqueo ({@code AGENTS.md}, "Cómo se trabaja" n.º 10, {@code carrera-sin-bloqueo}):
 * el test toma la fila del valor en su propia transacción (como otro cambio que todavía no confirmó), espera a
 * que el pedido quede trabado en ella, deja pasar un segundo y la suelta. La versión nueva lleva la hora de
 * después. Como {@code challenges.HoraDespuesDelBloqueoIT}.
 */
@IntegrationTest
class HoraDespuesDelBloqueoIT {

	private static final ParameterizedTypeReference<Map<String, Object>> MAPA = new ParameterizedTypeReference<>() { };

	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	HoraDespuesDelBloqueoIT(TestOrganizations organizations, JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** {@code ParameterService.change}: la versión 3, si esperó la fila, no queda con una hora anterior. */
	@Test
	void un_cambio_de_parametro_que_espera_la_fila_lleva_la_hora_de_despues_del_bloqueo() throws Exception {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);
		cambiar(admin, "/api/v1/administration/parameters/PAR-13", 5).expectStatus().isOk();

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar("administration_parameter_value",
				escuela.id(), "PAR-13",
				() -> cambiar(admin, "/api/v1/administration/parameters/PAR-13", 4).expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(200);
		assertThat(trabado.respuesta().getResponseBody()).containsEntry("version", 3);
		assertThat(hora("SELECT changed_at FROM administration_parameter_change WHERE organization_id = ?"
				+ " AND key = 'PAR-13' AND version = 3", escuela.id()))
				.as("la hora del historial es la de después del bloqueo").isAfterOrEqualTo(trabado.soltado());
		assertThat(hora("SELECT updated_at FROM administration_parameter_value WHERE organization_id = ? AND key = 'PAR-13'",
				escuela.id())).isAfterOrEqualTo(trabado.soltado());
	}

	/** {@code SettingService.change}: lo mismo con un ajuste. */
	@Test
	void un_cambio_de_ajuste_que_espera_la_fila_lleva_la_hora_de_despues_del_bloqueo() throws Exception {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);
		cambiar(admin, "/api/v1/administration/settings/SYS-01", "en").expectStatus().isOk();

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar("administration_setting_value",
				escuela.id(), "SYS-01",
				() -> cambiar(admin, "/api/v1/administration/settings/SYS-01", "pt").expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(200);
		assertThat(trabado.respuesta().getResponseBody()).containsEntry("version", 3);
		assertThat(hora("SELECT updated_at FROM administration_setting_value WHERE organization_id = ? AND key = 'SYS-01'",
				escuela.id())).as("la hora del cambio es la de después del bloqueo").isAfterOrEqualTo(trabado.soltado());
	}

	private static RestTestClient.ResponseSpec cambiar(RestTestClient admin, String uri, Object value) {
		Map<String, Object> body = new HashMap<>();
		body.put("value", value);
		return admin.put().uri(uri).contentType(MediaType.APPLICATION_JSON).body(body).exchange();
	}

	private Instant hora(String sql, UUID organizacion) {
		return jdbc.queryForObject(sql, Timestamp.class, organizacion).toInstant();
	}

	/**
	 * Toma la fila de {@code tabla} en una transacción del test, larga el pedido, espera a que esté trabado en
	 * ella, deja pasar un segundo y suelta.
	 */
	private <T> Trabado<T> trabar(String tabla, UUID organizacion, String clave, Callable<T> pedido) throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			Future<?> bloqueo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList("SELECT id FROM " + tabla + " WHERE organization_id = ? AND key = ? FOR UPDATE",
						organizacion, clave);
				tomada.countDown();
				try {
					soltar.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			Future<T> respuesta = hilos.submit(pedido);
			for (int i = 0; i < 200 && esperando(tabla) < 1; i++) {
				Thread.sleep(25);
			}
			assertThat(esperando(tabla)).as("el pedido espera la fila de " + tabla).isPositive();
			Thread.sleep(Duration.ofSeconds(1).toMillis());
			Instant soltado = Instant.now().truncatedTo(ChronoUnit.MICROS);
			soltar.countDown();
			bloqueo.get(10, TimeUnit.SECONDS);
			return new Trabado<>(respuesta.get(20, TimeUnit.SECONDS), soltado);
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	private record Trabado<T>(T respuesta, Instant soltado) {
	}

	private int esperando(String tabla) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE ?", Integer.class, "%" + tabla + "%");
	}
}
