package com.aulaquest.theoretical;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.challenges.application.AttemptExpirySweep;
import com.aulaquest.challenges.spi.AttemptCompletion;
import com.aulaquest.economy.EconomyInvariants;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.theoretical.domain.port.ManualGradings;
import com.aulaquest.theoretical.domain.port.TheoreticalLocks;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.cuenta;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.theoretical.Teorico.cargar;
import static com.aulaquest.theoretical.Teorico.entrada;
import static com.aulaquest.theoretical.Teorico.responder;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * El intento en corrección de verdad ({@code docs/specs/theoretical-correccion}, criterios 3 a 5). El test publica
 * con otra pregunta y la cambia en la base; los puntos del docente los escribe en la base y avisa con
 * {@code AttemptCompletion}, sin pasar por el guardado (ese lo miran {@code CorregirIT} y {@code PublicarNotaIT}).
 */
@IntegrationTest
class EnCorreccionTeoricaIT {

	private final TestOrganizations organizations;
	private final AttemptCompletion completion;
	private final AttemptExpirySweep sweep;
	private final ManualGradings gradings;
	private final TheoreticalLocks locks;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	EnCorreccionTeoricaIT(TestOrganizations organizations, AttemptCompletion completion, AttemptExpirySweep sweep,
			ManualGradings gradings, TheoreticalLocks locks, JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.completion = completion;
		this.sweep = sweep;
		this.gradings = gradings;
		this.locks = locks;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Test
	void con_una_abierta_respondida_queda_en_correccion_y_se_cierra_con_los_puntos_del_docente() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = conAbierta(curso, Map.of("retries", 0, "approvalThreshold", 60));
		// El primero se desaprueba entero: el segundo pone una vida en juego.
		entregar(curso.alumno(), id(abrir(curso.alumno(), desafio).expectStatus().isCreated())).expectStatus().isOk();
		Map<String, Object> abierto = body(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		assertThat(abierto).containsEntry("lifeAtStake", true);
		UUID intento = UUID.fromString((String) abierto.get("id"));
		responderTodo(curso, intento, "Porque sí");
		Map<String, Object> antes = cuenta(jdbc, curso.cohorte().id(), curso.alumnoId());

		Map<String, Object> entregado = body(entregar(curso.alumno(), intento).expectStatus().isOk());

		assertThat(entregado).containsEntry("status", "OPEN").containsEntry("gradingPending", true)
				.containsEntry("score", null).containsEntry("coinsAwarded", null).containsEntry("xpAwarded", null);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).isEqualTo(antes).containsEntry("reserved_lives", 1);
		Map<String, Object> fila = correccion(intento);
		assertThat(fila).containsEntry("open_questions", 1).containsEntry("cohort_id", curso.cohorte().id())
				.containsEntry("challenge_id", desafio).containsEntry("student_id", curso.alumnoId())
				.containsEntry("graded_at", null).containsEntry("done_at", null);

		// Otra entrega no anota otra vez; abrir devuelve el mismo; no se escribe ni se archiva.
		assertThat(body(entregar(curso.alumno(), intento).expectStatus().isOk())).containsEntry("gradingPending", true);
		assertThat(correccion(intento)).isEqualTo(fila);
		assertThat(id(abrir(curso.alumno(), desafio).expectStatus().isOk())).isEqualTo(intento);
		problema(responder(curso.alumno(), intento, 2, Map.of("text", "tarde")), 409, "attempt-closed");
		problema(Desafios.archivar(curso.docente(), desafio), 409, "conflict");
		Desafios.archivarCohorte(curso.docente(), curso.cohorte(), curso.inscripcion()).expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.type").isEqualTo(Desafios.PROBLEM + "cohort-archive-blocked")
				.jsonPath("$.reason").isEqualTo("OPEN_CHALLENGE_ATTEMPTS");

		corregir(curso, intento, "25");

		assertThat(estado(intento)).containsEntry("status", "GRADED").containsEntry("score", "75.00")
				.containsEntry("closed_by", "STUDENT").containsEntry("coins_awarded", 50);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("reserved_lives", 0)
				.containsEntry("lives", antes.get("lives"));
		assertThat(obtenido(intento)).containsExactly("50.00", "25.00");
		Map<String, Object> cuentaDespues = cuenta(jdbc, curso.cohorte().id(), curso.alumnoId());
		TenantScope.run(curso.escuela().id(), () -> completion.complete(intento));
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).isEqualTo(cuentaDespues);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void sin_abiertas_respondidas_se_cierra_en_el_momento_y_la_abierta_vale_0() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = conAbierta(curso, Map.of("retries", 3));
		for (String texto : new String[] { null, "", "  \n\t " }) {
			UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
			responder(curso.alumno(), intento, 1, Map.of("value", true)).expectStatus().isOk();
			if (texto != null) {
				responder(curso.alumno(), intento, 2, Map.of("text", texto)).expectStatus().isOk();
			}

			assertThat(body(entregar(curso.alumno(), intento).expectStatus().isOk())).containsEntry("status", "GRADED")
					.containsEntry("gradingPending", false).containsEntry("score", 50.0);
			assertThat(obtenido(intento)).containsExactly("50.00", "0.00");
			assertThat(jdbc.queryForObject("SELECT count(*) FROM theoretical_grading WHERE attempt_id = ?", Integer.class,
					intento)).isZero();
		}
	}

	@Test
	void un_vencido_con_abierta_respondida_queda_en_correccion_y_se_cierra_por_su_hora() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = conAbierta(curso, Map.of("timeLimitMinutes", 30));
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		responderTodo(curso, intento, "Antes de la hora");
		jdbc.update("UPDATE challenges_attempt SET expires_at = now() - interval '1 minute' WHERE id = ?", intento);
		Instant antes = Instant.now().minusSeconds(1);

		sweep.closeExpired(Instant.now());

		assertThat(estado(intento)).containsEntry("status", "OPEN").containsEntry("grading_requested_by", "EXPIRY");
		assertThat(((Timestamp) correccion(intento).get("submitted_at")).toInstant()).isAfter(antes);
		corregir(curso, intento, "0");
		assertThat(estado(intento)).containsEntry("status", "GRADED").containsEntry("closed_by", "EXPIRY")
				.containsEntry("score", "50.00");
	}

	/** Los puntos ya guardados y sin publicar: la entrega siguiente cierra y marca la corrección hecha. */
	@Test
	void sin_los_puntos_no_se_cierra_y_con_ellos_guardados_otra_entrega_lo_cierra() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID intento = id(abrir(curso.alumno(), conAbierta(curso, Map.of())).expectStatus().isCreated());
		responderTodo(curso, intento, "Texto");
		entregar(curso.alumno(), intento).expectStatus().isOk();
		org.assertj.core.api.Assertions
				.assertThatThrownBy(() -> TenantScope.run(curso.escuela().id(), () -> completion.complete(intento)))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("sin los puntos del docente");
		assertThat(estado(intento)).containsEntry("status", "OPEN");

		puntuar(curso, intento, "50");

		assertThat(body(entregar(curso.alumno(), intento).expectStatus().isOk())).containsEntry("status", "GRADED")
				.containsEntry("score", 100.0);
		assertThat(correccion(intento).get("done_at")).isNotNull();
	}

	@Test
	void el_bloqueo_de_la_correccion_espera_y_relee_la_fila() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID intento = id(abrir(curso.alumno(), conAbierta(curso, Map.of())).expectStatus().isCreated());
		responderTodo(curso, intento, "Texto");
		entregar(curso.alumno(), intento).expectStatus().isOk();
		CountDownLatch leida = new CountDownLatch(1);
		CountDownLatch tomada = new CountDownLatch(1);
		ExecutorService hilo = Executors.newSingleThreadExecutor();
		try {
			Future<Boolean> otro = hilo.submit(() -> TenantScope.call(curso.escuela().id(),
					() -> transaction.execute(tx -> {
						assertThat(gradings.findByAttemptId(intento).orElseThrow().isGraded()).isFalse();
						leida.countDown();
						try {
							tomada.await(10, TimeUnit.SECONDS);
						} catch (InterruptedException e) {
							Thread.currentThread().interrupt();
						}
						return locks.lockGrading(intento).orElseThrow().isGraded();
					})));
			assertThat(leida.await(10, TimeUnit.SECONDS)).isTrue();
			transaction.executeWithoutResult(tx -> {
				puntuar(curso, intento, "50");
				tomada.countDown();
				for (int i = 0; i < 200 && esperando() < 1; i++) {
					try {
						Thread.sleep(25);
					} catch (InterruptedException e) {
						Thread.currentThread().interrupt();
					}
				}
				assertThat(esperando()).as("el bloqueo espera").isEqualTo(1);
			});
			assertThat(otro.get(20, TimeUnit.SECONDS)).isTrue();
		} finally {
			tomada.countDown();
			hilo.shutdownNow();
		}
	}

	@Test
	void con_dos_abiertas_y_una_en_blanco_solo_cuenta_la_respondida() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = conAbierta(curso, Map.of());
		cambiar(desafio, 1, cargar(curso.docente(), curso.cohorte().id(),
				Teorico.pregunta("OPEN_ANSWER", "Otra abierta", Map.of(), Map.of())));
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		responder(curso.alumno(), intento, 1, Map.of("text", "  ")).expectStatus().isOk();
		responder(curso.alumno(), intento, 2, Map.of("text", "Algo")).expectStatus().isOk();

		entregar(curso.alumno(), intento).expectStatus().isOk();

		assertThat(correccion(intento)).containsEntry("open_questions", 1);
	}

	/**
	 * Las dos entregas se cruzan de verdad: la tabla de correcciones está tomada para que la primera no pueda
	 * terminar mientras la segunda llega. La segunda espera el intento y ve la corrección que anotó la primera.
	 */
	@Test
	void dos_entregas_a_la_vez_dejan_una_sola_correccion() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID intento = id(abrir(curso.alumno(), conAbierta(curso, Map.of())).expectStatus().isCreated());
		responderTodo(curso, intento, "Texto");
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			List<Future<Map<String, Object>>> entregas = transaction.execute(tx -> {
				jdbc.execute("LOCK TABLE theoretical_grading IN EXCLUSIVE MODE");
				List<Future<Map<String, Object>>> dos = List.of(
						hilos.submit(() -> body(entregar(curso.alumno(), intento).expectStatus().isOk())),
						hilos.submit(() -> body(entregar(curso.alumno(), intento).expectStatus().isOk())));
				for (int i = 0; i < 200 && esperandoUnBloqueo() < 2; i++) {
					try {
						Thread.sleep(25);
					} catch (InterruptedException e) {
						Thread.currentThread().interrupt();
					}
				}
				assertThat(esperandoUnBloqueo()).as("las dos entregas esperan").isEqualTo(2);
				return dos;
			});
			for (Future<Map<String, Object>> entrega : entregas) {
				assertThat(entrega.get(20, TimeUnit.SECONDS)).containsEntry("status", "OPEN")
						.containsEntry("gradingPending", true);
			}
		} finally {
			hilos.shutdownNow();
		}

		assertThat(jdbc.queryForObject("SELECT count(*) FROM theoretical_grading WHERE attempt_id = ?", Integer.class,
				intento)).isEqualTo(1);
		assertThat(estado(intento)).containsEntry("status", "OPEN").containsEntry("grading_requested_by", "STUDENT")
				.containsEntry("score", null);
	}

	/** Publicado con dos de verdadero o falso de 50; la segunda se cambia por una abierta. */
	private UUID conAbierta(Desafios.Curso curso, Map<String, Object> datos) {
		UUID cohorte = curso.cohorte().id();
		UUID desafio = Teorico.publicado(curso, datos,
				entrada(cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("VF", true, 0)), 50),
				entrada(cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("A cambiar", true, 0)), 50));
		UUID abierta = cargar(curso.docente(), cohorte, Teorico.pregunta("OPEN_ANSWER", "Abierta", Map.of(), Map.of()));
		cambiar(desafio, 2, abierta);
		return desafio;
	}

	private void cambiar(UUID desafio, int posicion, UUID pregunta) {
		assertThat(jdbc.update("UPDATE theoretical_composition_entry SET question_version_id ="
				+ " (SELECT id FROM theoretical_question_version WHERE question_id = ?) WHERE position = ? AND composition_id ="
				+ " (SELECT id FROM theoretical_composition WHERE challenge_id = ?)", pregunta, posicion, desafio)).isEqualTo(1);
	}

	private int esperandoUnBloqueo() {
		return jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock'", Integer.class);
	}

	private void responderTodo(Desafios.Curso curso, UUID intento, String texto) {
		responder(curso.alumno(), intento, 1, Map.of("value", true)).expectStatus().isOk();
		responder(curso.alumno(), intento, 2, Map.of("text", texto)).expectStatus().isOk();
	}

	/** Lo que va a hacer el guardado del docente: los puntos de la abierta y la corrección marcada. */
	private void puntuar(Desafios.Curso curso, UUID intento, String puntos) {
		assertThat(jdbc.update("UPDATE theoretical_attempt_question SET earned = ?::numeric WHERE attempt_id = ?"
				+ " AND position = 2", puntos, intento)).isEqualTo(1);
		assertThat(jdbc.update("UPDATE theoretical_grading SET graded_at = now(), graded_by = ? WHERE attempt_id = ?",
				curso.alumnoId(), intento)).isEqualTo(1);
	}

	private void corregir(Desafios.Curso curso, UUID intento, String puntos) {
		puntuar(curso, intento, puntos);
		TenantScope.run(curso.escuela().id(), () -> completion.complete(intento));
	}

	private Map<String, Object> correccion(UUID intento) {
		return jdbc.queryForMap("SELECT * FROM theoretical_grading WHERE attempt_id = ?", intento);
	}

	private Map<String, Object> estado(UUID intento) {
		return jdbc.queryForMap("SELECT status, score::text AS score, closed_by, grading_requested_by, coins_awarded"
				+ " FROM challenges_attempt WHERE id = ?", intento);
	}

	private List<String> obtenido(UUID intento) {
		return jdbc.queryForList("SELECT earned::text FROM theoretical_attempt_question WHERE attempt_id = ?"
				+ " ORDER BY position", String.class, intento);
	}

	private int esperando() {
		return jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE ?", Integer.class, "%theoretical_grading%");
	}
}
