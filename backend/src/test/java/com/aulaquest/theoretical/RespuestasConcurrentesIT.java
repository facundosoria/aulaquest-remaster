package com.aulaquest.theoretical;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.theoretical.Teorico.cargar;
import static com.aulaquest.theoretical.Teorico.entrada;
import static com.aulaquest.theoretical.Teorico.responder;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Criterio 15: guardar una respuesta mientras otro pedido entrega el mismo intento. El test toma la fila del
 * intento en su transacción, larga los dos pedidos en el orden que quiere, espera a que los dos estén trabados
 * en ella y la suelta: PostgreSQL se la da en el orden en que llegaron.
 */
@IntegrationTest
class RespuestasConcurrentesIT {

	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	RespuestasConcurrentesIT(TestOrganizations organizations, JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Test
	void la_respuesta_que_llega_antes_de_la_entrega_cuenta() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID intento = abierto(curso);

		Map<String, Integer> estados = cruzar(intento, "guardar",
				() -> responder(curso.alumno(), intento, 1, Map.of("value", true)),
				"entregar", () -> entregar(curso.alumno(), intento));

		assertThat(estados).containsEntry("guardar", 200).containsEntry("entregar", 200);
		assertThat(jdbc.queryForObject("SELECT score::text FROM challenges_attempt WHERE id = ?", String.class, intento))
				.isEqualTo("100.00");
		assertThat(guardadasDespuesDelCierre(intento)).isZero();
	}

	@Test
	void la_respuesta_que_llega_despues_de_la_entrega_da_409_y_no_queda() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID intento = abierto(curso);

		Map<String, Integer> estados = cruzar(intento, "entregar", () -> entregar(curso.alumno(), intento),
				"guardar", () -> responder(curso.alumno(), intento, 1, Map.of("value", true)));

		assertThat(estados).containsEntry("entregar", 200).containsEntry("guardar", 409);
		assertThat(jdbc.queryForObject("SELECT score::text FROM challenges_attempt WHERE id = ?", String.class, intento))
				.isEqualTo("0.00");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM theoretical_answer WHERE attempt_id = ?", Integer.class,
				intento)).isZero();
		assertThat(guardadasDespuesDelCierre(intento)).isZero();
	}

	private Map<String, Integer> cruzar(UUID intento, String primero, Supplier<RestTestClient.ResponseSpec> uno,
			String segundo, Supplier<RestTestClient.ResponseSpec> otro) throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(3);
		try {
			Future<?> bloqueo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList("SELECT id FROM challenges_attempt WHERE id = ? FOR UPDATE", intento);
				tomada.countDown();
				try {
					soltar.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			Future<EntityExchangeResult<String>> a = hilos.submit(() -> uno.get().expectBody(String.class).returnResult());
			esperar(1);
			Future<EntityExchangeResult<String>> b = hilos.submit(() -> otro.get().expectBody(String.class).returnResult());
			esperar(2);
			soltar.countDown();
			bloqueo.get(10, TimeUnit.SECONDS);
			return Map.of(primero, a.get(20, TimeUnit.SECONDS).getStatus().value(), segundo,
					b.get(20, TimeUnit.SECONDS).getStatus().value());
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	private void esperar(int cuantos) throws InterruptedException {
		for (int i = 0; i < 200 && trabados() < cuantos; i++) {
			Thread.sleep(25);
		}
		assertThat(trabados()).as("pedidos que esperan la fila del intento").isEqualTo(cuantos);
	}

	private int trabados() {
		return jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE '%challenges_attempt%'", Integer.class);
	}

	private int guardadasDespuesDelCierre(UUID intento) {
		return jdbc.queryForObject("SELECT count(*) FROM theoretical_answer r JOIN challenges_attempt a ON a.id = r.attempt_id"
				+ " WHERE a.id = ? AND r.saved_at > a.closed_at", Integer.class, intento);
	}

	private static UUID abierto(Desafios.Curso curso) {
		UUID desafio = Teorico.publicado(curso, Map.of(), entrada(cargar(curso.docente(), curso.cohorte().id(),
				Teorico.verdaderoFalso("Verdadero o falso", true, 0)), 100));
		return id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
	}
}
