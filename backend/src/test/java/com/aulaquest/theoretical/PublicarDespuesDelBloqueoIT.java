package com.aulaquest.theoretical;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.theoretical.Teorico.cargar;
import static com.aulaquest.theoretical.Teorico.componerCon;
import static com.aulaquest.theoretical.Teorico.entrada;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code challenges.ChallengeService.publish} con el contenido teórico de verdad: publicar le pide a
 * {@code theoretical} que congele la composición, y eso espera la fila si otro la tiene (un {@code compose} sin
 * confirmar). La hora de la publicación es la de después de esperar ({@code AGENTS.md}, "Cómo se trabaja" n.º 10,
 * {@code carrera-sin-bloqueo}): con la de antes, el desafío quedaba publicado antes que el último cambio de su
 * composición y que su congelamiento.
 */
@IntegrationTest
class PublicarDespuesDelBloqueoIT {

	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	PublicarDespuesDelBloqueoIT(TestOrganizations organizations, JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Test
	void publicar_mientras_otro_tiene_la_composicion_lleva_la_hora_de_despues() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = Desafios.crear(curso.docente(), curso.cohorte().id(), Map.of());
		UUID pregunta = cargar(curso.docente(), curso.cohorte().id(), Teorico.verdaderoFalso("P1", true, 0));
		componerCon(curso.docente(), desafio, entrada(pregunta, 100)).expectStatus().isOk();

		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		Instant soltado;
		int estado;
		try {
			Future<?> bloqueo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList("SELECT id FROM theoretical_composition WHERE challenge_id = ? FOR UPDATE", desafio);
				tomada.countDown();
				try {
					soltar.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			Future<Integer> publicar = hilos.submit(() -> Desafios.publicar(curso.docente(), desafio).returnResult()
					.getStatus().value());
			for (int i = 0; i < 200 && esperando() < 1; i++) {
				Thread.sleep(25);
			}
			assertThat(esperando()).as("publicar espera la composición").isEqualTo(1);
			Thread.sleep(Duration.ofSeconds(1).toMillis());
			soltado = Instant.now().truncatedTo(ChronoUnit.MICROS);
			soltar.countDown();
			bloqueo.get(10, TimeUnit.SECONDS);
			estado = publicar.get(20, TimeUnit.SECONDS);
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}

		assertThat(estado).isEqualTo(200);
		Instant publicado = jdbc.queryForObject("SELECT published_at FROM challenges_challenge WHERE id = ?",
				Timestamp.class, desafio).toInstant();
		assertThat(publicado).as("la hora de la publicación es la de después del bloqueo").isAfterOrEqualTo(soltado);
		assertThat(jdbc.queryForObject("SELECT created_at FROM challenges_version WHERE challenge_id = ? AND number = 1",
				Timestamp.class, desafio).toInstant()).isEqualTo(publicado);
		assertThat(jdbc.queryForObject("SELECT frozen_at FROM theoretical_composition WHERE challenge_id = ?",
				Timestamp.class, desafio).toInstant()).as("la composición se congela antes o a la vez que se publica")
				.isBeforeOrEqualTo(publicado);
	}

	private int esperando() {
		return jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE ?", Integer.class, "%theoretical_composition%");
	}
}
