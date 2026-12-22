package com.aulaquest.grading;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.grading.spi.GradingQueue;
import com.aulaquest.grading.spi.GradingTicket;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Criterios 4 y 5: los cupos del alumno y de la instalación, también con dos pedidos a la vez. */
@IntegrationTest
class CuposIT {

	private final TestOrganizations organizations;
	private final GradingQueue queue;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	private final Cola cola;

	@Autowired
	CuposIT(TestOrganizations organizations, GradingQueue queue, JdbcTemplate jdbc,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.queue = queue;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
		this.cola = new Cola(queue, transaction);
	}

	@Test
	void un_alumno_con_3_sin_terminar_recibe_429_al_cuarto() {
		TestOrganization escuela = organizations.create();
		UUID alumno = UUID.randomUUID();
		for (int i = 1; i <= 3; i++) {
			cola.encolar(escuela.id(), Cola.pedido("entrega-" + i, alumno));
		}

		assertThatThrownBy(() -> cola.encolar(escuela.id(), Cola.pedido("entrega-4", alumno)))
				.isInstanceOfSatisfying(ProblemException.class, e -> {
					assertThat(e.type()).isEqualTo(ProblemType.GRADING_BUSY);
					assertThat(e.properties()).containsEntry("retryAfterSeconds", 60);
				});
		// El repetido no pide cupo, otro alumno y la prueba del docente (sin alumno) entran.
		assertThat(cola.encolar(escuela.id(), Cola.pedido("entrega-3", alumno)).repeated()).isTrue();
		assertThat(cola.encolar(escuela.id(), Cola.pedido("otro-alumno", UUID.randomUUID())).repeated()).isFalse();
		assertThat(cola.encolar(escuela.id(), Cola.pedido("del-docente", null)).repeated()).isFalse();
		assertThat(sinTerminar(escuela.id(), alumno)).isEqualTo(3);
	}

	/** El cupo del alumno es por organización: el mismo id en otra no cuenta. */
	@Test
	void el_cupo_del_alumno_es_de_su_organizacion() {
		TestOrganization una = organizations.create();
		TestOrganization otra = organizations.create();
		UUID alumno = UUID.randomUUID();
		for (int i = 1; i <= 3; i++) {
			cola.encolar(una.id(), Cola.pedido("entrega-" + i, alumno));
		}

		assertThat(cola.encolar(otra.id(), Cola.pedido("entrega-1", alumno)).repeated()).isFalse();
	}

	@Test
	void con_100_esperando_en_la_instalacion_el_siguiente_recibe_429() {
		Cola.vaciar(jdbc);
		try {
			TestOrganization escuela = organizations.create();
			TestOrganization otra = organizations.create();
			for (int i = 0; i < 100; i++) {
				cola.encolar(i % 2 == 0 ? escuela.id() : otra.id(), Cola.pedido("lleno-" + i, null));
			}

			assertThatThrownBy(() -> cola.encolar(otra.id(), Cola.pedido("el-101", UUID.randomUUID())))
					.isInstanceOfSatisfying(ProblemException.class, e -> {
						assertThat(e.type()).isEqualTo(ProblemType.GRADING_QUEUE_FULL);
						assertThat(e.properties()).containsEntry("retryAfterSeconds", 30);
					});
			// Solo cuentan los que esperan worker: con uno tomado, entra otro.
			jdbc.update("UPDATE grading_queue_entry SET status = 'RUNNING', lease_hash = repeat('a', 64),"
					+ " lease_expires_at = now() + interval '1 hour', worker_id = 'w', attempts = 1"
					+ " WHERE job_id = (SELECT job_id FROM grading_queue_entry WHERE status = 'QUEUED' LIMIT 1)");
			assertThat(cola.encolar(otra.id(), Cola.pedido("el-101", null)).repeated()).isFalse();
		} finally {
			Cola.vaciar(jdbc);
		}
	}

	/**
	 * Criterio 5: el alumno tiene 2 sin terminar y dos pedidos llegan a la vez. El primero encola y no confirma
	 * todavía; el segundo espera el candado de la cola. Al confirmar el primero, el segundo cuenta 3 y recibe 429.
	 */
	@Test
	void dos_pedidos_a_la_vez_con_2_sin_terminar_entra_uno_solo() throws Exception {
		TestOrganization escuela = organizations.create();
		UUID alumno = UUID.randomUUID();
		cola.encolar(escuela.id(), Cola.pedido("entrega-1", alumno));
		cola.encolar(escuela.id(), Cola.pedido("entrega-2", alumno));
		CountDownLatch encolado = new CountDownLatch(1);
		CountDownLatch confirmar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			Future<GradingTicket> primero = hilos.submit(() -> TenantScope.call(escuela.id(),
					() -> transaction.execute(tx -> {
						GradingTicket ticket = queue.submit(Cola.pedido("entrega-3", alumno));
						encolado.countDown();
						try {
							confirmar.await(20, TimeUnit.SECONDS);
						} catch (InterruptedException e) {
							Thread.currentThread().interrupt();
						}
						return ticket;
					})));
			assertThat(encolado.await(10, TimeUnit.SECONDS)).isTrue();
			Future<GradingTicket> segundo = hilos.submit(
					() -> cola.encolar(escuela.id(), Cola.pedido("entrega-4", alumno)));
			for (int i = 0; i < 200 && esperandoElCandado() < 1; i++) {
				Thread.sleep(25);
			}
			assertThat(esperandoElCandado()).as("el segundo espera el candado de la cola").isPositive();
			confirmar.countDown();

			assertThat(primero.get(10, TimeUnit.SECONDS).repeated()).isFalse();
			assertThatThrownBy(() -> segundo.get(10, TimeUnit.SECONDS))
					.hasCauseInstanceOf(ProblemException.class)
					.satisfies(e -> assertThat(((ProblemException) e.getCause()).type()).isEqualTo(ProblemType.GRADING_BUSY));
			assertThat(sinTerminar(escuela.id(), alumno)).isEqualTo(3);
		} finally {
			confirmar.countDown();
			hilos.shutdownNow();
		}
	}

	private int sinTerminar(UUID organizacion, UUID alumno) {
		return jdbc.queryForObject("SELECT count(*) FROM grading_queue_entry WHERE organization_id = ? AND student_id = ?"
				+ " AND status IN ('QUEUED', 'RUNNING')", Integer.class, organizacion, alumno);
	}

	private int esperandoElCandado() {
		return jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE '%grading_queue_lock%'", Integer.class);
	}
}
