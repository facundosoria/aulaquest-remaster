package com.aulaquest.theoretical;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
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
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.challenges.Desafios.crear;
import static org.assertj.core.api.Assertions.assertThat;

/** El banco y la composición frente al archivo de la cohorte: cada escritura lo espera y recibe 409. */
@IntegrationTest
class BancoCohorteArchivadaIT {

	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	BancoCohorteArchivadaIT(TestOrganizations organizations, JdbcTemplate jdbc,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Test
	void con_el_archivo_de_la_cohorte_en_curso_cada_escritura_lo_espera_y_recibe_409() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		RestTestClient docente = curso.docente();
		UUID cohorte = curso.cohorte().id();
		Map<String, Object> pregunta = Teorico.verdaderoFalso("Una", true, 0);
		UUID cargada = Teorico.cargar(docente, cohorte, pregunta);
		UUID desafio = crear(docente, cohorte, Map.of());
		List<Supplier<RestTestClient.ResponseSpec>> escrituras = List.of(
				() -> Teorico.cargarPedido(docente, cohorte, pregunta),
				() -> Desafios.put(docente, Teorico.BASE + "/questions/{id}", pregunta, cargada),
				() -> docente.delete().uri(Teorico.BASE + "/questions/{id}", cargada).exchange(),
				() -> Teorico.componerCon(docente, desafio, Teorico.entrada(cargada, 100)));

		for (Supplier<RestTestClient.ResponseSpec> escritura : escrituras) {
			assertThat(mientrasSeArchiva(cohorte, escritura)).isEqualTo(409);
			jdbc.update("UPDATE courses_cohort SET status = 'ACTIVE' WHERE id = ?", cohorte);
		}
		assertThat(jdbc.queryForObject("SELECT count(*) FROM theoretical_question WHERE cohort_id = ? AND deleted_at IS NULL",
				Integer.class, cohorte)).isEqualTo(1);
	}

	/** Cambia el estado sin confirmar, como el archivo; lanza el pedido y confirma cuando ya está esperando. */
	private int mientrasSeArchiva(UUID cohorte, Supplier<RestTestClient.ResponseSpec> pedido) throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			Future<?> archivo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.update("UPDATE courses_cohort SET status = 'ARCHIVED' WHERE id = ?", cohorte);
				tomada.countDown();
				try {
					soltar.await(20, TimeUnit.SECONDS);
				}
				catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			Future<Integer> estado = hilos.submit(() -> pedido.get().expectBody().returnResult().getStatus().value());
			Instant limite = Instant.now().plus(Duration.ofSeconds(10));
			while (!estado.isDone() && esperando() == 0 && Instant.now().isBefore(limite)) {
				Thread.sleep(10);
			}
			soltar.countDown();
			archivo.get(10, TimeUnit.SECONDS);
			return estado.get(10, TimeUnit.SECONDS);
		}
		finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	private int esperando() {
		return jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock'", Integer.class);
	}
}
