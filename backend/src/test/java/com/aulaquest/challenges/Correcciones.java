package com.aulaquest.challenges;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.challenges.application.GradeCorrector;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/** Lo que repiten los tests de corregir una nota: llaman al servicio como lo hará el endpoint. No es un bean. */
final class Correcciones {

	private final GradeCorrector corrector;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	Correcciones(GradeCorrector corrector, JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.corrector = corrector;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** El docente de la organización, con los permisos de corregir. */
	static AuthenticatedUser docente(Desafios.Curso curso) {
		return persona(curso, curso.escuela().user(Role.PROFESSOR).id(), "PROFESSOR",
				Set.of("challenges.results.read", "challenges.results.correct"));
	}

	static AuthenticatedUser persona(Desafios.Curso curso, UUID cuenta, String rol, Set<String> permisos) {
		return new AuthenticatedUser(cuenta, curso.escuela().id(), UUID.randomUUID(), rol, permisos, false);
	}

	static GradeCorrector.Command pedido(int revision, String nota) {
		return new GradeCorrector.Command(UUID.randomUUID(), revision, new BigDecimal(nota), "Revisé la respuesta");
	}

	GradeCorrector.Correction corregir(Desafios.Curso curso, AuthenticatedUser quien, UUID intento,
			GradeCorrector.Command pedido) {
		return TenantScope.call(curso.escuela().id(), () -> corrector.correct(quien, intento, pedido));
	}

	/** El docente corrige partiendo de la revisión que el intento tiene ahora. */
	GradeCorrector.Correction corregir(Desafios.Curso curso, UUID intento, String nota) {
		return corregir(curso, docente(curso), intento, pedido(revision(intento), nota));
	}

	int revision(UUID intento) {
		return jdbc.queryForObject("SELECT revision FROM challenges_attempt WHERE id = ?", Integer.class, intento);
	}

	Map<String, Object> intento(UUID intento) {
		return jdbc.queryForMap("SELECT score::text AS score, passed, coins_awarded, xp_awarded, life_lost,"
				+ " life_recovered, revision, unrecovered_coins::text AS unrecovered, rewards_suppressed"
				+ " FROM challenges_attempt WHERE id = ?", intento);
	}

	Map<String, Object> resultado(UUID desafio) {
		return jdbc.queryForMap("SELECT status, counted_score::text AS score, counted_attempt_id, first_passed_at"
				+ " FROM challenges_result WHERE challenge_id = ?", desafio);
	}

	String saldo(Desafios.Curso curso) {
		return Desafios.cuenta(jdbc, curso.cohorte().id(), curso.alumnoId()).get("balance").toString();
	}

	/** "vidas reservadas". */
	String vidas(Desafios.Curso curso) {
		Map<String, Object> cuenta = Desafios.cuenta(jdbc, curso.cohorte().id(), curso.alumnoId());
		return cuenta.get("lives") + " " + cuenta.get("reserved_lives");
	}

	int revisiones(UUID intento) {
		return jdbc.queryForObject("SELECT count(*) FROM challenges_grade_revision WHERE attempt_id = ?", Integer.class,
				intento);
	}

	int ajustes(UUID intento) {
		return jdbc.queryForObject("SELECT count(*) FROM economy_settlement_adjustment WHERE attempt_id = ?",
				Integer.class, intento);
	}

	static UUID id(Map<String, Object> intento) {
		return UUID.fromString((String) intento.get("id"));
	}

	/**
	 * Toma las filas que pida {@code consulta}, larga el primer trabajo y el segundo (cuando el primero ya espera) y
	 * las suelta: entran en ese orden.
	 *
	 * @return lo que devolvió cada uno, o lo que lanzó
	 */
	List<Object> enFila(String consulta, UUID argumento, Callable<Object> primero, Callable<Object> segundo)
			throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		int[] freno = new int[1];
		ExecutorService hilos = Executors.newFixedThreadPool(3);
		try {
			Future<?> bloqueo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList(consulta, argumento);
				freno[0] = jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
				tomada.countDown();
				try {
					soltar.await(30, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			List<Future<Object>> trabajos = new ArrayList<>();
			for (Callable<Object> trabajo : List.of(primero, segundo)) {
				trabajos.add(hilos.submit(trabajo));
				esperando(freno[0], trabajos.size());
			}
			soltar.countDown();
			bloqueo.get(10, TimeUnit.SECONDS);
			List<Object> hechos = new ArrayList<>();
			for (Future<Object> trabajo : trabajos) {
				try {
					hechos.add(trabajo.get(20, TimeUnit.SECONDS));
				} catch (ExecutionException e) {
					hechos.add(e.getCause());
				}
			}
			return hechos;
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	/** Hasta que {@code cuantas} conexiones esperan, directa o indirectamente, a la que tiene las filas. */
	private void esperando(int freno, int cuantas) throws InterruptedException {
		int hay = 0;
		for (int i = 0; i < 200 && hay < cuantas; i++) {
			Thread.sleep(25);
			hay = jdbc.queryForObject("""
					WITH RECURSIVE esperan(pid) AS (
					    SELECT pid FROM pg_stat_activity WHERE ? = ANY(pg_blocking_pids(pid))
					    UNION
					    SELECT a.pid FROM pg_stat_activity a JOIN esperan e ON e.pid = ANY(pg_blocking_pids(a.pid))
					)
					SELECT COUNT(*) FROM esperan""", Integer.class, freno);
		}
		assertThat(hay).as("trabajos esperando").isGreaterThanOrEqualTo(cuantas);
	}
}
