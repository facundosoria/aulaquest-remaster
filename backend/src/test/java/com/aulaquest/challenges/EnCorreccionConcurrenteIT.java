package com.aulaquest.challenges;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.challenges.application.AttemptExpirySweep;
import com.aulaquest.challenges.spi.AttemptCompletion;
import com.aulaquest.challenges.spi.AttemptDirectory;
import com.aulaquest.challenges.spi.AttemptLocks;
import com.aulaquest.economy.EconomyInvariants;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.challenges.Desafios.BASE;
import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.cuenta;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.get;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Las carreras del intento en corrección ({@code practical/T1}), con hilos y transacciones reales. El test toma la
 * fila del resultado del alumno en su propia transacción, espera a que los pedidos estén trabados en ella y recién
 * ahí la suelta: los dos avisos, o el aviso y la entrega, deciden con el intento releído después del bloqueo y
 * liquidan una sola vez; la tarea de vencimiento que esperaba no cierra un intento que entró en corrección.
 */
@IntegrationTest
class EnCorreccionConcurrenteIT {

	private final TestOrganizations organizations;
	private final DesafiosIT.Contenido contenido;
	private final DesafiosIT.Oyente oyente;
	private final Correccion correccion;
	private final AttemptExpirySweep sweep;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	EnCorreccionConcurrenteIT(TestOrganizations organizations, DesafiosIT.Contenido contenido, DesafiosIT.Oyente oyente,
			AttemptCompletion completion, AttemptLocks locks, AttemptDirectory directory, AttemptExpirySweep sweep,
			PlatformTransactionManager transactions, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.contenido = contenido;
		this.oyente = oyente;
		this.correccion = new Correccion(completion, locks, directory, transactions, jdbc);
		this.sweep = sweep;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	/**
	 * Dos avisos a la vez, con una vida en juego y desaprobado: se pide la nota una vez, hay un solo asiento de vida
	 * y un solo evento, y el cierre lleva la hora de después del bloqueo.
	 */
	@Test
	void dos_avisos_a_la_vez_liquidan_una_sola_vez() throws Exception {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID desafio = publicado(curso, contenido, Map.of(), 0, 0);
		intentar(curso.alumno(), desafio);
		contenido.programar(desafio).notaPendiente();
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		entregar(curso.alumno(), intento).expectStatus().isOk();

		Instant soltado = cruzar(desafio, 2, () -> { }, aviso(escuela, intento), aviso(escuela, intento));

		Map<String, Object> cerrado = body(get(curso.alumno(), BASE + "/attempts/{id}", intento));
		assertThat(cerrado).containsEntry("status", "GRADED").containsEntry("passed", false)
				.containsEntry("lifeLost", true).containsEntry("gradingPending", false);
		assertThat(Instant.parse((String) cerrado.get("closedAt"))).as("la hora del cierre es la de después del bloqueo")
				.isAfterOrEqualTo(soltado);
		assertThat(contenido.programar(desafio).corregidos()).isEqualTo(2);
		assertThat(correccion.asientosDeVida(intento)).isEqualTo(1);
		assertThat(oyente.corregidos(intento)).hasSize(1);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("lives", 2)
				.containsEntry("reserved_lives", 0);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/**
	 * El aviso y otra entrega del alumno a la vez, con la nota ya lista y aprobado: cualquiera de los dos lo cierra y
	 * el otro lo encuentra cerrado. Un solo asiento de monedas.
	 */
	@Test
	void el_aviso_y_otra_entrega_a_la_vez_pagan_una_sola_vez() throws Exception {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID desafio = publicado(curso, contenido, Map.of(), 80);
		contenido.programar(desafio).notaPendiente();
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		entregar(curso.alumno(), intento).expectStatus().isOk();
		contenido.programar(desafio).notaLista();
		List<Map<String, Object>> entregas = new ArrayList<>();

		cruzar(desafio, 2, () -> { }, aviso(escuela, intento), () -> {
			entregas.add(body(entregar(curso.alumno(), intento).expectStatus().isOk()));
			return null;
		});

		assertThat(entregas).singleElement().satisfies(e -> assertThat(e).containsEntry("status", "GRADED")
				.containsEntry("closedBy", "STUDENT").containsEntry("coinsAwarded", 50));
		assertThat(body(get(curso.alumno(), BASE + "/attempts/{id}", intento))).isEqualTo(entregas.getFirst());
		assertThat(contenido.programar(desafio).corregidos()).isEqualTo(1);
		assertThat(correccion.asientosDeMonedas(intento)).isEqualTo(1);
		assertThat(oyente.corregidos(intento)).hasSize(1);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId()).get("balance").toString()).isEqualTo("50.00");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/**
	 * La tarea de vencimiento ya eligió el intento (vencido y sin corrección pedida) y espera el resultado; mientras
	 * tanto el intento entra en corrección. Con los bloqueos lo relee y no lo toma: ni lo cierra ni le pregunta al
	 * contenido.
	 */
	@Test
	void la_tarea_que_esperaba_un_intento_que_entro_en_correccion_no_lo_toma() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("timeLimitMinutes", 30), 70);
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		jdbc.update("UPDATE challenges_attempt SET expires_at = ? WHERE id = ?",
				Timestamp.from(Instant.now().minusSeconds(5)), intento);

		// Lo que deja una entrega con la nota pendiente, confirmado junto con la fila del resultado.
		cruzar(desafio, 1, () -> jdbc.update("UPDATE challenges_attempt SET grading_requested_at = now(),"
				+ " grading_requested_by = 'STUDENT' WHERE id = ?", intento), () -> sweep.closeExpired(Instant.now()));

		assertThat(correccion.fila(intento)).containsEntry("status", "OPEN").containsEntry("closed_by", null)
				.containsEntry("grading_requested_by", "STUDENT");
		assertThat(contenido.programar(desafio).arranques()).isEmpty();
		assertThat(contenido.programar(desafio).corregidos()).isZero();
	}

	/**
	 * El intento vence mientras abrir espera la fila del resultado, y la nota queda pendiente: la apertura lo deja en
	 * corrección y devuelve ese mismo (200), sin crear otro.
	 */
	@Test
	void abrir_mientras_vence_con_la_nota_pendiente_devuelve_el_mismo_en_correccion() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("timeLimitMinutes", 30, "retries", 3), 70);
		contenido.programar(desafio).notaPendiente();
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		List<Map<String, Object>> aperturas = new ArrayList<>();

		cruzar(desafio, 1, () -> jdbc.update("UPDATE challenges_attempt SET expires_at = ? WHERE id = ?",
				Timestamp.from(Instant.now().minusSeconds(1)), intento), () -> {
			aperturas.add(body(abrir(curso.alumno(), desafio).expectStatus().isOk()));
			return null;
		});

		assertThat(aperturas).singleElement().satisfies(a -> assertThat(a).containsEntry("id", intento.toString())
				.containsEntry("status", "OPEN").containsEntry("gradingPending", true));
		assertThat(correccion.fila(intento)).containsEntry("grading_requested_by", "EXPIRY");
		assertThat(contenido.programar(desafio).arranques()).hasSize(1);
	}

	private Callable<Object> aviso(TestOrganization escuela, UUID intento) {
		return () -> {
			correccion.completar(escuela.id(), intento);
			return null;
		};
	}

	/**
	 * Toma la fila del resultado del alumno en una transacción del test, larga los pedidos, espera a que haya
	 * {@code esperan} trabados en {@code challenges_result}, hace {@code antesDeSoltar} en esa misma transacción y
	 * confirma.
	 *
	 * @return la hora en que soltó
	 */
	@SafeVarargs
	private Instant cruzar(UUID desafio, int esperan, Runnable antesDeSoltar, Callable<Object>... pedidos) throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(pedidos.length + 1);
		try {
			Future<?> bloqueo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList("SELECT id FROM challenges_result WHERE challenge_id = ? FOR UPDATE", desafio);
				tomada.countDown();
				try {
					soltar.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
				antesDeSoltar.run();
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			List<Future<Object>> respuestas = new ArrayList<>();
			for (Callable<Object> pedido : pedidos) {
				respuestas.add(hilos.submit(pedido));
			}
			for (int i = 0; i < 200 && esperandoResultado() < esperan; i++) {
				Thread.sleep(50);
			}
			assertThat(esperandoResultado()).as("los pedidos esperan la fila del resultado").isGreaterThanOrEqualTo(esperan);
			Instant soltado = Instant.now().truncatedTo(ChronoUnit.MICROS);
			soltar.countDown();
			bloqueo.get(10, TimeUnit.SECONDS);
			for (Future<Object> respuesta : respuestas) {
				respuesta.get(20, TimeUnit.SECONDS);
			}
			return soltado;
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	private int esperandoResultado() {
		return jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE '%challenges_result%'", Integer.class);
	}
}
