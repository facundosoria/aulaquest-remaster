package com.aulaquest.economy;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.economy.Economia.ajuste;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * La hora se toma después del bloqueo ({@code AGENTS.md}, "Cómo se trabaja" n.º 10, {@code carrera-sin-bloqueo}):
 * el test toma la cuenta del alumno en su propia transacción, espera a que el ajuste quede trabado en ella,
 * deja pasar el tiempo y recién ahí la suelta. Como {@code challenges.HoraDespuesDelBloqueoIT}.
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

	/**
	 * {@code GrantService}: un ajuste que espera la cuenta del alumno queda con la hora de después del bloqueo,
	 * como sus asientos. Con la hora de antes, el ajuste quedaba anterior a lo que hizo quien tenía la cuenta.
	 */
	@Test
	void un_ajuste_que_espera_la_cuenta_lleva_la_hora_de_despues_del_bloqueo() throws Exception {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		Economia.validado(docente, escuela.as(Role.STUDENT), cohorte, "1");
		UUID alumno = escuela.user(Role.STUDENT).id();
		UUID grantId = UUID.randomUUID();

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(
				"SELECT id FROM economy_account WHERE cohort_id = ? AND student_id = ? FOR UPDATE", cohorte.id(), alumno,
				() -> ajuste(docente, cohorte.id(), grantId, "CREDIT", 10, "CLASS_PARTICIPATION", null, List.of(alumno))
						.expectBody(MAPA).returnResult());

		assertThat(trabado.respuesta().getStatus().is2xxSuccessful())
				.as(String.valueOf(trabado.respuesta().getResponseBody())).isTrue();
		assertThat(jdbc.queryForObject("SELECT created_at FROM economy_coin_grant WHERE id = ?", Timestamp.class, grantId)
				.toInstant()).as("la hora del ajuste es la de después del bloqueo").isAfterOrEqualTo(trabado.soltado());
		assertThat(jdbc.queryForObject("SELECT created_at FROM economy_coin_entry WHERE reference_id = ?", Timestamp.class,
				grantId).toInstant()).isAfterOrEqualTo(trabado.soltado());
		EconomyInvariants.assertHold(jdbc, cohorte.id());
	}

	/**
	 * Toma la cuenta en una transacción del test, larga el pedido, espera a que esté trabado en
	 * {@code economy_account}, deja pasar un segundo y suelta.
	 */
	private <T> Trabado<T> trabar(String tomar, UUID cohorte, UUID alumno, Callable<T> pedido) throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			Future<?> bloqueo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList(tomar, cohorte, alumno);
				tomada.countDown();
				try {
					soltar.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			Future<T> respuesta = hilos.submit(pedido);
			for (int i = 0; i < 200 && esperando() < 1; i++) {
				Thread.sleep(25);
			}
			assertThat(esperando()).as("el pedido espera la cuenta").isPositive();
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

	private int esperando() {
		return jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE ?", Integer.class, "%economy_account%");
	}
}
