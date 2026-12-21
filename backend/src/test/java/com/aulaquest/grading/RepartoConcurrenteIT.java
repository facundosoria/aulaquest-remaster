package com.aulaquest.grading;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.grading.Trabajador.Respuesta;
import com.aulaquest.grading.spi.GradingQueue;
import com.aulaquest.grading.spi.GradingTicket;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Criterio 9: dos workers a la vez nunca reciben el mismo trabajo. Y, a pedido, cuánto tarda repartir con 4 workers. */
@IntegrationTest
class RepartoConcurrenteIT {

	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	private final Cola cola;
	private final Trabajador worker;

	@Autowired
	RepartoConcurrenteIT(TestOrganizations organizations, GradingQueue queue, JdbcTemplate jdbc,
			PlatformTransactionManager transactions, @LocalServerPort int puerto) {
		this.organizations = organizations;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
		this.cola = new Cola(queue, transaction);
		this.worker = new Trabajador(puerto);
	}

	@BeforeEach
	@AfterEach
	void vaciarLaCola() {
		Cola.vaciar(jdbc);
	}

	/**
	 * Una transacción del test tiene el candado de la cola; los dos workers piden trabajo y quedan esperándolo (el
	 * test lo ve en {@code pg_stat_activity}). Al soltarlo, van de a uno: el primero recibe el único trabajo y el
	 * segundo, 204.
	 */
	@Test
	void dos_workers_a_la_vez_con_un_solo_trabajo_uno_lo_recibe_y_el_otro_204() throws Exception {
		TestOrganization escuela = organizations.create();
		GradingTicket ticket = cola.encolar(escuela.id(), Cola.pedido("entrega-1", UUID.randomUUID()));
		CountDownLatch tomado = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(3);
		try {
			Future<?> candado = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList("SELECT id FROM grading_queue_lock WHERE id = 1 FOR UPDATE");
				tomado.countDown();
				try {
					soltar.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomado.await(10, TimeUnit.SECONDS)).isTrue();
			Future<Respuesta> uno = hilos.submit(() -> worker.pedir("w1", "java21-junit"));
			Future<Respuesta> otro = hilos.submit(() -> worker.pedir("w2", "java21-junit"));
			for (int i = 0; i < 200 && esperandoElCandado() < 2; i++) {
				Thread.sleep(25);
			}
			assertThat(esperandoElCandado()).as("los dos esperan el candado de la cola").isEqualTo(2);
			soltar.countDown();
			candado.get(10, TimeUnit.SECONDS);

			List<Integer> estados = List.of(uno.get(10, TimeUnit.SECONDS).status(), otro.get(10, TimeUnit.SECONDS).status());
			assertThat(estados).containsExactlyInAnyOrder(200, 204);
			Respuesta ganador = uno.get().status() == 200 ? uno.get() : otro.get();
			assertThat(ganador.json().path("jobId").asString()).isEqualTo(ticket.jobId().toString());
			assertThat(jdbc.queryForObject("SELECT attempts FROM grading_queue_entry WHERE job_id = ?", Integer.class,
					ticket.jobId())).isEqualTo(1);
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	/** Sin nada que los ordene desde afuera: 20 veces, un trabajo y dos workers que salen juntos. */
	@Test
	void sueltos_veinte_veces_nunca_reciben_los_dos_el_mismo() throws Exception {
		TestOrganization escuela = organizations.create();
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			for (int vuelta = 0; vuelta < 20; vuelta++) {
				cola.encolar(escuela.id(), Cola.pedido("entrega-" + vuelta, null));
				CountDownLatch largada = new CountDownLatch(1);
				List<Future<Respuesta>> pedidos = new ArrayList<>();
				for (String id : List.of("w1", "w2")) {
					pedidos.add(hilos.submit(() -> {
						largada.await();
						return worker.pedir(id, "java21-junit");
					}));
				}
				largada.countDown();
				List<Integer> estados = new ArrayList<>();
				for (Future<Respuesta> pedido : pedidos) {
					estados.add(pedido.get(10, TimeUnit.SECONDS).status());
				}
				assertThat(estados).as("vuelta %d", vuelta).containsExactlyInAnyOrder(200, 204);
			}
		} finally {
			hilos.shutdownNow();
		}
	}

	/**
	 * La medición de {@code grading/T5}: 100 en cola, 4 workers que piden hasta vaciarla. Cada trabajo sale una sola
	 * vez. Imprime el total y el pedido más lento para anotarlos en {@code PLAN.md} §12. No corre en cada build (el
	 * criterio 9 lo cubren los dos de arriba): {@code ./mvnw verify -Dmodulo=grading -Dmedir=grading}.
	 */
	@Test
	@EnabledIfSystemProperty(named = "medir", matches = "grading")
	void cien_en_cola_y_cuatro_workers_cada_trabajo_sale_una_vez() throws Exception {
		TestOrganization a = organizations.create();
		TestOrganization b = organizations.create();
		for (int i = 0; i < 100; i++) {
			cola.encolar(i % 2 == 0 ? a.id() : b.id(), Cola.pedido("entrega-" + i, null));
		}
		Set<String> recibidos = ConcurrentHashMap.newKeySet();
		List<Long> demoras = java.util.Collections.synchronizedList(new ArrayList<>());
		ExecutorService hilos = Executors.newFixedThreadPool(4);
		CountDownLatch largada = new CountDownLatch(1);
		List<Future<Integer>> workers = new ArrayList<>();
		for (int w = 0; w < 4; w++) {
			String id = "w" + w;
			workers.add(hilos.submit(() -> {
				largada.await();
				int propios = 0;
				while (true) {
					long antes = System.nanoTime();
					Respuesta respuesta = worker.pedir(id, "java21-junit");
					demoras.add(System.nanoTime() - antes);
					if (respuesta.status() == 204) {
						return propios;
					}
					assertThat(respuesta.status()).isEqualTo(200);
					assertThat(recibidos.add(respuesta.json().path("jobId").asString())).as("repetido").isTrue();
					propios++;
				}
			}));
		}
		long inicio = System.nanoTime();
		largada.countDown();
		int total = 0;
		for (Future<Integer> w : workers) {
			total += w.get(60, TimeUnit.SECONDS);
		}
		long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - inicio);
		hilos.shutdownNow();

		assertThat(total).isEqualTo(100);
		assertThat(recibidos).hasSize(100);
		List<Long> ordenadas = demoras.stream().sorted().toList();
		System.out.printf("MEDICION grading/T5: 100 trabajos, 4 workers, %d pedidos en %d ms; mediana %d ms, p95 %d ms,"
				+ " máximo %d ms%n", ordenadas.size(), ms, TimeUnit.NANOSECONDS.toMillis(ordenadas.get(ordenadas.size() / 2)),
				TimeUnit.NANOSECONDS.toMillis(ordenadas.get((int) (ordenadas.size() * 0.95))),
				TimeUnit.NANOSECONDS.toMillis(ordenadas.getLast()));
	}

	private int esperandoElCandado() {
		return jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE '%grading_queue_lock%'", Integer.class);
	}
}
