package com.aulaquest.grading;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.grading.Trabajador.Respuesta;
import com.aulaquest.grading.Trabajador.Tomado;
import com.aulaquest.grading.application.LeaseExpirySweep;
import com.aulaquest.grading.spi.GradingQueue;
import com.aulaquest.grading.spi.GradingTicket;
import com.aulaquest.grading.spi.JobStatus;
import com.aulaquest.grading.spi.event.GradingFinished;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Criterio 14: el lease vence. La tarea se llama directo con una hora fija una hora más adelante, que es la "hora del
 * test": el lease de un trabajo de 120 s vence a los 270.
 */
@IntegrationTest
class LeaseIT {

	private final TestOrganizations organizations;
	private final LeaseExpirySweep sweep;
	private final JdbcTemplate jdbc;
	private final FuentesDePrueba fuentes;
	private final TransactionTemplate transaction;
	private final Clock clock;
	private final Cola cola;
	private final Trabajador worker;

	@Autowired
	LeaseIT(TestOrganizations organizations, GradingQueue queue, LeaseExpirySweep sweep, JdbcTemplate jdbc,
			FuentesDePrueba fuentes, PlatformTransactionManager transactions, Clock clock, @LocalServerPort int puerto) {
		this.organizations = organizations;
		this.sweep = sweep;
		this.jdbc = jdbc;
		this.fuentes = fuentes;
		this.transaction = new TransactionTemplate(transactions);
		this.clock = clock;
		this.cola = new Cola(queue, transaction);
		this.worker = new Trabajador(puerto);
	}

	@BeforeEach
	@AfterEach
	void vaciarLaCola() {
		Cola.vaciar(jdbc);
	}

	private Instant dentroDeUnaHora() {
		return clock.instant().plus(Duration.ofHours(1));
	}

	@Test
	void vencido_vuelve_a_la_cola_una_vez_y_la_segunda_queda_infra_failed() {
		TestOrganization escuela = organizations.create();
		GradingTicket ticket = cola.encolar(escuela.id(), Cola.pedido("entrega-1", UUID.randomUUID()));
		fuentes.contenido("codigo-entrega-1", new byte[] {1, 2, 3});
		Tomado primero = worker.tomar("w1", "java21-junit");

		assertThat(sweep.expire(clock.instant())).as("todavía no vence").isZero();
		assertThat(sweep.expire(dentroDeUnaHora())).isEqualTo(1);

		assertThat(fila(ticket.jobId())).isEqualTo("QUEUED 1 QUEUED sin-lease");
		Tomado segundo = worker.tomar("w2", "java21-junit");
		assertThat(segundo.jobId()).isEqualTo(ticket.jobId());
		assertThat(segundo.lease()).isNotEqualTo(primero.lease());
		assertThat(fila(ticket.jobId())).isEqualTo("RUNNING 2 RUNNING con-lease");
		// El primero, con su lease viejo, ya no ve nada.
		assertThat(worker.bajar(primero.jobId(), primero.lease(), "source").status()).isEqualTo(404);
		assertThat(worker.mandar(primero.jobId(), primero.lease(),
				Trabajador.completado("basicos", "10", "10", 3, 3)).status()).isEqualTo(404);
		assertThat(fuentes.terminadosDe(ticket.jobId())).isEmpty();

		assertThat(sweep.expire(dentroDeUnaHora())).isEqualTo(1);

		assertThat(fila(ticket.jobId())).isEqualTo("INFRA_FAILED 2 CLOSED sin-lease");
		assertThat(fuentes.terminadosDe(ticket.jobId())).singleElement().satisfies(evento -> {
			assertThat(evento.status()).isEqualTo(JobStatus.INFRA_FAILED);
			assertThat(evento.outcome()).isNull();
		});
		assertThat(worker.mandar(segundo.jobId(), segundo.lease(),
				Trabajador.completado("basicos", "10", "10", 3, 3)).status()).isEqualTo(404);
		assertThat(worker.pedir("w3", "java21-junit").status()).isEqualTo(204);
		assertThat(sweep.expire(dentroDeUnaHora())).isZero();
		assertThat(fuentes.terminadosDe(ticket.jobId())).hasSize(1);
	}

	@Test
	void un_error_en_uno_no_frena_a_los_demas() {
		TestOrganization escuela = organizations.create();
		UUID alumno = UUID.randomUUID();
		GradingTicket roto = cola.encolar(escuela.id(), Cola.pedido("entrega-1", alumno));
		GradingTicket sano = cola.encolar(escuela.id(), Cola.pedido("entrega-2", alumno));
		worker.tomar("w1", "java21-junit");
		worker.tomar("w1", "java21-junit");
		// El trabajo terminó por fuera y su entrada quedó tomada: devolverlo a la cola falla.
		jdbc.update("UPDATE grading_job SET status = 'INFRA_FAILED', finished_at = now() WHERE id = ?", roto.jobId());

		assertThat(sweep.expire(dentroDeUnaHora())).isEqualTo(1);

		assertThat(fila(roto.jobId())).isEqualTo("INFRA_FAILED 1 RUNNING con-lease");
		assertThat(fila(sano.jobId())).isEqualTo("QUEUED 1 QUEUED sin-lease");
	}

	/**
	 * El resultado y el vencimiento llegan a la vez. Una transacción del test tiene la entrada; el resultado espera,
	 * después el vencimiento espera detrás. Al soltar, el resultado termina el trabajo y el vencimiento, que relee la
	 * entrada bloqueada, ya no lo encuentra tomado: no lo devuelve a la cola ni publica otro evento.
	 */
	@Test
	void el_resultado_y_el_vencimiento_a_la_vez_gana_uno_solo() throws Exception {
		TestOrganization escuela = organizations.create();
		GradingTicket ticket = cola.encolar(escuela.id(), Cola.pedido("entrega-1", UUID.randomUUID()));
		Tomado tomado = worker.tomar("w1", "java21-junit");
		CountDownLatch bloqueada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(3);
		try {
			Future<?> entrada = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList("SELECT job_id FROM grading_queue_entry WHERE job_id = ? FOR UPDATE", ticket.jobId());
				bloqueada.countDown();
				try {
					soltar.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(bloqueada.await(10, TimeUnit.SECONDS)).isTrue();
			Future<Respuesta> resultado = hilos.submit(() -> worker.mandar(tomado.jobId(), tomado.lease(),
					Trabajador.completado("basicos", "10", "10", 3, 3)));
			esperarQueEsperen(1);
			Future<Integer> vencimiento = hilos.submit(() -> sweep.expire(dentroDeUnaHora()));
			esperarQueEsperen(2);
			soltar.countDown();
			entrada.get(10, TimeUnit.SECONDS);

			assertThat(resultado.get(10, TimeUnit.SECONDS).status()).isEqualTo(200);
			assertThat(vencimiento.get(10, TimeUnit.SECONDS)).isZero();
			assertThat(fila(ticket.jobId())).isEqualTo("DONE 1 CLOSED con-lease");
			assertThat(fuentes.terminadosDe(ticket.jobId())).extracting(GradingFinished::status)
					.containsExactly(JobStatus.DONE);
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	/**
	 * Orden de bloqueos ({@code plan.md}, "Enfoque"): mandar el resultado bloquea la entrada y después el trabajo. Una
	 * transacción del test tiene el trabajo; mientras el resultado lo espera, la entrada ya tiene que ser suya: otra
	 * transacción no la consigue. Leer la entrada sin bloquearla, o bloquearla después del trabajo, lo rompe.
	 */
	@Test
	void el_resultado_bloquea_la_entrada_antes_que_el_trabajo() throws Exception {
		TestOrganization escuela = organizations.create();
		GradingTicket ticket = cola.encolar(escuela.id(), Cola.pedido("entrega-1", UUID.randomUUID()));
		Tomado tomado = worker.tomar("w1", "java21-junit");

		int status = conElTrabajoBloqueado(ticket.jobId(), () -> worker.mandar(tomado.jobId(), tomado.lease(),
				Trabajador.completado("basicos", "10", "10", 3, 3)).status());

		assertThat(status).isEqualTo(200);
		assertThat(fila(ticket.jobId())).isEqualTo("DONE 1 CLOSED con-lease");
	}

	/** Lo mismo para el vencimiento: bloquea la entrada antes que el trabajo. */
	@Test
	void el_vencimiento_bloquea_la_entrada_antes_que_el_trabajo() throws Exception {
		TestOrganization escuela = organizations.create();
		GradingTicket ticket = cola.encolar(escuela.id(), Cola.pedido("entrega-1", UUID.randomUUID()));
		worker.tomar("w1", "java21-junit");

		int vencidos = conElTrabajoBloqueado(ticket.jobId(), () -> sweep.expire(dentroDeUnaHora()));

		assertThat(vencidos).isEqualTo(1);
		assertThat(fila(ticket.jobId())).isEqualTo("QUEUED 1 QUEUED sin-lease");
	}

	/**
	 * Corre la operación con el trabajo bloqueado por una transacción del test. Cuando la operación espera el
	 * trabajo, comprueba que la entrada ya está bloqueada ({@code FOR UPDATE NOWAIT} falla con {@code 55P03}); después
	 * suelta el trabajo y devuelve lo que dio la operación.
	 */
	private <T> T conElTrabajoBloqueado(UUID jobId, Callable<T> operacion) throws Exception {
		CountDownLatch bloqueado = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			Future<?> trabajo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList("SELECT id FROM grading_job WHERE id = ? FOR UPDATE", jobId);
				bloqueado.countDown();
				try {
					soltar.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(bloqueado.await(10, TimeUnit.SECONDS)).isTrue();
			Future<T> operada = hilos.submit(operacion);
			for (int i = 0; i < 200 && esperandoElTrabajo() < 1; i++) {
				Thread.sleep(25);
			}
			assertThat(esperandoElTrabajo()).as("la operación espera el trabajo").isEqualTo(1);

			assertThatThrownBy(() -> transaction.executeWithoutResult(tx -> jdbc.queryForList(
					"SELECT job_id FROM grading_queue_entry WHERE job_id = ? FOR UPDATE NOWAIT", jobId)))
					.as("la entrada ya la bloqueó la operación, antes de esperar el trabajo")
					.rootCause().isInstanceOfSatisfying(SQLException.class,
							e -> assertThat(e.getSQLState()).isEqualTo("55P03"));

			soltar.countDown();
			trabajo.get(10, TimeUnit.SECONDS);
			return operada.get(10, TimeUnit.SECONDS);
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	private int esperandoElTrabajo() {
		return jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE '%from grading_job %'", Integer.class);
	}

	private void esperarQueEsperen(int cuantos) throws InterruptedException {
		for (int i = 0; i < 200 && esperandoLaEntrada() < cuantos; i++) {
			Thread.sleep(25);
		}
		assertThat(esperandoLaEntrada()).as("esperan la entrada").isEqualTo(cuantos);
	}

	private int esperandoLaEntrada() {
		return jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE '%grading_queue_entry%'", Integer.class);
	}

	/** Estado del trabajo, veces tomado, estado de la entrada y si guarda un lease. */
	private String fila(UUID jobId) {
		return jdbc.queryForObject("SELECT j.status || ' ' || e.attempts || ' ' || e.status || ' ' ||"
				+ " CASE WHEN e.lease_hash IS NULL THEN 'sin-lease' ELSE 'con-lease' END"
				+ " FROM grading_job j JOIN grading_queue_entry e ON e.job_id = j.id WHERE j.id = ?", String.class, jobId);
	}
}
