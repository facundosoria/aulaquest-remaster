package com.aulaquest.economy;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import com.aulaquest.courses.spi.CohortDirectory;
import com.aulaquest.courses.spi.CohortRoster;
import com.aulaquest.courses.spi.CohortSummary;
import com.aulaquest.courses.spi.RosterStudent;
import com.aulaquest.economy.application.AccountLifecycle;
import com.aulaquest.economy.application.AccountSweep;
import com.aulaquest.economy.domain.port.Accounts;
import com.aulaquest.economy.spi.ChallengeStakes;
import com.aulaquest.economy.spi.LifeStake;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.economy.Economia.en;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * El repaso diario de cuentas ({@code PLAN.md} §11 n.º 500 a 503). El aviso "perdido" es un cambio en
 * {@code courses} hecho con SQL: queda lo que dejó el commit sin que el oyente corra.
 */
@IntegrationTest
class RepasoDeCuentasIT {

	private final TestOrganizations organizations;
	private final Economia economia;
	private final ChallengeStakes stakes;
	private final AccountSweep sweep;
	private final AccountLifecycle lifecycle;
	private final Accounts accounts;
	private final CohortDirectory cohorts;
	private final CohortRoster roster;
	private final ObjectProvider<ScheduledTaskHolder> schedulers;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	RepasoDeCuentasIT(TestOrganizations organizations, AccountService identities, RestTestClient http,
			ChallengeStakes stakes, AccountSweep sweep, AccountLifecycle lifecycle, Accounts accounts,
			CohortDirectory cohorts, CohortRoster roster,
			ObjectProvider<ScheduledTaskHolder> schedulers, JdbcTemplate jdbc,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.economia = new Economia(identities, http);
		this.stakes = stakes;
		this.sweep = sweep;
		this.lifecycle = lifecycle;
		this.accounts = accounts;
		this.cohorts = cohorts;
		this.roster = roster;
		this.schedulers = schedulers;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Test
	void cierra_la_cuenta_del_que_ya_no_cursa_y_libera_su_vida_una_sola_vez() {
		Curso curso = curso();
		Alumno retirado = alumno(curso, "2");
		Alumno suspendido = alumno(curso, "3");
		reservar(curso, retirado);
		reservar(curso, suspendido);
		jdbc.update("UPDATE identity_account SET status = 'SUSPENDED' WHERE id = ?", suspendido.id());
		perderRetiro(retirado);
		// Volvió a inscribirse y espera la aprobación: todavía no cursa (n.º 501).
		Economia.inscribir(retirado.cliente(), curso.cohorte(), "2");

		assertThat(sweep.sweepOrganization(curso.escuela().id())).isEqualTo(1);

		assertThat(cuenta(curso, retirado.id())).containsEntry("status", "UNENROLLED").containsEntry("reserved_lives", 0)
				.containsEntry("lives", 3);
		assertThat(jdbc.queryForObject("SELECT h.release_reason FROM economy_life_hold h JOIN economy_account a"
				+ " ON a.id = h.account_id WHERE a.cohort_id = ? AND a.student_id = ?", String.class,
				curso.cohorte().id(), retirado.id())).isEqualTo("ACCOUNT_CLOSED");
		// El suspendido sigue validado en courses: ni la cuenta ni su vida en juego se tocan.
		assertThat(cuenta(curso, suspendido.id())).containsEntry("status", "OPEN").containsEntry("reserved_lives", 1);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());

		Map<String, Object> antes = cuenta(curso, retirado.id());
		assertThat(sweep.sweepOrganization(curso.escuela().id())).isZero();
		assertThat(cuenta(curso, retirado.id())).isEqualTo(antes);
	}

	/** El archivo y un retiro anterior perdidos: quedan como si los dos avisos hubieran llegado en orden. */
	@Test
	void cierra_las_cuentas_de_una_cohorte_archivada_y_recuerda_quien_ya_estaba_retirado() {
		Curso curso = curso();
		Alumno retirado = alumno(curso, "2");
		perderRetiro(retirado);
		jdbc.update("UPDATE courses_cohort SET status = 'ARCHIVED' WHERE id = ?", curso.cohorte().id());

		assertThat(sweep.sweepOrganization(curso.escuela().id())).isEqualTo(3);

		assertThat(cuenta(curso, curso.alumno().id())).containsEntry("status", "ARCHIVED")
				.containsEntry("withdrawn_at_archive", false);
		assertThat(cuenta(curso, retirado.id())).containsEntry("status", "ARCHIVED")
				.containsEntry("withdrawn_at_archive", true);
		assertThat(sweep.sweepOrganization(curso.escuela().id())).isZero();
	}

	/** La tarea repasa todas las organizaciones; una cohorte dada de baja no se toca. */
	@Test
	void repasa_cada_organizacion_y_no_toca_una_cohorte_dada_de_baja() {
		Curso uno = curso();
		Curso otro = curso();
		Curso baja = curso();
		perderRetiro(uno.alumno());
		perderRetiro(otro.alumno());
		perderRetiro(baja.alumno());
		jdbc.update("UPDATE courses_cohort SET active = false WHERE id = ?", baja.cohorte().id());

		List<UUID> escuelas = List.of(uno.escuela().id(), otro.escuela().id(), baja.escuela().id());
		// Solo las de este test: las demás clases corren a la vez sobre la misma base.
		assertThat(new AccountSweep(() -> escuelas, accounts, cohorts, roster, lifecycle).sweep()).isEqualTo(2);

		assertThat(cuenta(uno, uno.alumno().id())).containsEntry("status", "UNENROLLED");
		assertThat(cuenta(otro, otro.alumno().id())).containsEntry("status", "UNENROLLED");
		assertThat(cuenta(baja, baja.alumno().id())).containsEntry("status", "OPEN");
	}

	@Test
	void si_courses_falla_no_se_cierra_nada() {
		Curso curso = curso();
		perderRetiro(curso.alumno());
		CohortRoster caido = cohortId -> {
			throw new IllegalStateException("courses no contesta");
		};
		CohortDirectory caida = new CohortDirectory() {
			@Override
			public Optional<CohortSummary> find(UUID cohortId) {
				throw new IllegalStateException("courses no contesta");
			}

			@Override
			public List<CohortSummary> active() {
				return List.of();
			}
		};

		assertThat(repaso(cohorts, caido).sweepOrganization(curso.escuela().id())).isZero();
		assertThat(repaso(caida, roster).sweepOrganization(curso.escuela().id())).isZero();

		assertThat(cuenta(curso, curso.alumno().id())).containsEntry("status", "OPEN");
	}

	/** La primera por id tiene una reserva que el contador no cuenta: su cierre lanza, y la otra se cierra. */
	@Test
	void una_cuenta_que_falla_no_frena_a_las_demas() {
		Curso curso = curso();
		Alumno segundo = alumno(curso, "2");
		reservar(curso, curso.alumno());
		reservar(curso, segundo);
		List<UUID> enOrden = jdbc.queryForList(
				"SELECT student_id FROM economy_account WHERE cohort_id = ? ORDER BY id", UUID.class,
				curso.cohorte().id());
		jdbc.update("UPDATE economy_account SET reserved_lives = 0 WHERE cohort_id = ? AND student_id = ?",
				curso.cohorte().id(), enOrden.get(0));
		perderRetiro(curso.alumno());
		perderRetiro(segundo);

		assertThat(sweep.sweepOrganization(curso.escuela().id())).isEqualTo(1);

		assertThat(cuenta(curso, enOrden.get(0))).containsEntry("status", "OPEN");
		assertThat(cuenta(curso, enOrden.get(1))).containsEntry("status", "UNENROLLED");
	}

	/** La reinscripción confirma entre la lista de {@code courses} y el cierre: se vuelve a preguntar. */
	@Test
	void quien_se_reinscribe_despues_de_la_lista_queda_con_la_cuenta_abierta() {
		Curso curso = curso();
		perderRetiro(curso.alumno());
		UUID inscripcion = Economia.inscribir(curso.alumno().cliente(), curso.cohorte(), "1");
		CohortRoster deAntes = cohortId -> {
			List<RosterStudent> lista = roster.validatedStudents(cohortId);
			aprobar(curso, inscripcion);
			return lista;
		};

		assertThat(repaso(cohorts, deAntes).sweepOrganization(curso.escuela().id())).isZero();

		assertThat(cuenta(curso, curso.alumno().id())).containsEntry("status", "OPEN");
	}

	/**
	 * La reinscripción confirma cuando el repaso ya preguntó y todavía no confirmó: el test frena el repaso
	 * tomando la fila de la reserva. El aviso de la aprobación espera la cuenta y la reabre.
	 */
	@Test
	void quien_se_reinscribe_mientras_se_cierra_termina_con_la_cuenta_abierta() throws Exception {
		Curso curso = curso();
		reservar(curso, curso.alumno());
		perderRetiro(curso.alumno());
		UUID inscripcion = Economia.inscribir(curso.alumno().cliente(), curso.cohorte(), "1");

		int cerradas = frenado("SELECT h.id FROM economy_life_hold h JOIN economy_account a ON a.id = h.account_id"
				+ " WHERE a.cohort_id = ? FOR UPDATE OF h", curso, inscripcion);

		assertThat(cerradas).isEqualTo(1);
		assertThat(cuenta(curso, curso.alumno().id())).containsEntry("status", "OPEN").containsEntry("reserved_lives", 0);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** La reinscripción confirma mientras el repaso espera la cuenta: se decide con lo que hay después. */
	@Test
	void la_decision_se_toma_despues_de_bloquear_la_cuenta() throws Exception {
		Curso curso = curso();
		reservar(curso, curso.alumno());
		perderRetiro(curso.alumno());
		UUID inscripcion = Economia.inscribir(curso.alumno().cliente(), curso.cohorte(), "1");

		int cerradas = frenado("SELECT id FROM economy_account WHERE cohort_id = ? FOR UPDATE", curso, inscripcion);

		assertThat(cerradas).isZero();
		assertThat(cuenta(curso, curso.alumno().id())).containsEntry("status", "OPEN").containsEntry("reserved_lives", 1);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** A quien cursa lo dice la lista de la cohorte: su cuenta no se bloquea ni se pregunta una por una. */
	@Test
	void la_cuenta_de_quien_cursa_no_se_toca() throws Exception {
		Curso curso = curso();
		ExecutorService hilo = Executors.newSingleThreadExecutor();
		try {
			transaction.executeWithoutResult(tx -> {
				jdbc.queryForList("SELECT id FROM economy_account WHERE cohort_id = ? FOR UPDATE", curso.cohorte().id());
				try {
					assertThat(hilo.submit(() -> sweep.sweepOrganization(curso.escuela().id())).get(10, TimeUnit.SECONDS))
							.isZero();
				} catch (Exception e) {
					throw new IllegalStateException("El repaso esperó la cuenta de quien cursa", e);
				}
			});
		} finally {
			hilo.shutdownNow();
		}
	}

	/**
	 * Falla solo el retiro: el test retiene la cuenta del retirado y cancela la sentencia del repaso que la
	 * espera. Si el repaso siguiera con el archivo, volvería a esperar esa fila y no terminaría.
	 */
	@Test
	void si_un_retiro_falla_la_cohorte_archivada_se_archiva_otro_dia() {
		Curso curso = curso();
		Alumno retirado = alumno(curso, "2");
		perderRetiro(retirado);
		jdbc.update("UPDATE courses_cohort SET status = 'ARCHIVED' WHERE id = ?", curso.cohorte().id());
		ExecutorService hilo = Executors.newSingleThreadExecutor();
		try {
			transaction.executeWithoutResult(tx -> {
				jdbc.queryForList("SELECT id FROM economy_account WHERE cohort_id = ? AND student_id = ? FOR UPDATE",
						curso.cohorte().id(), retirado.id());
				int freno = pid();
				Future<Integer> repaso = hilo.submit(() -> sweep.sweepOrganization(curso.escuela().id()));
				try {
					esperarBloqueos(freno, 1, repaso);
					assertThat(jdbc.queryForList("SELECT pg_cancel_backend(pid) FROM pg_stat_activity"
							+ " WHERE ? = ANY(pg_blocking_pids(pid))", Boolean.class, freno)).containsExactly(true);
					assertThat(repaso.get(10, TimeUnit.SECONDS)).isZero();
				} catch (InterruptedException | ExecutionException | TimeoutException e) {
					throw new AssertionError("El repaso no terminó bien (si es por tiempo, siguió con el archivo tras el retiro fallido)", e);
				}
			});
		} finally {
			hilo.shutdownNow();
		}
		assertThat(cuenta(curso, retirado.id())).containsEntry("status", "OPEN");
		assertThat(cuenta(curso, curso.alumno().id())).containsEntry("status", "OPEN");

		assertThat(sweep.sweepOrganization(curso.escuela().id())).isEqualTo(3);
		assertThat(cuenta(curso, retirado.id())).containsEntry("withdrawn_at_archive", true);
	}

	/** Más cuentas que una tanda, puestas con SQL: ninguna es de alguien que cursa. */
	@Test
	void recorre_todas_las_tandas() {
		Curso curso = curso();
		assertThat(jdbc.update("""
				INSERT INTO economy_account (id, organization_id, cohort_id, student_id, balance, lives, status,
				    created_at, updated_at)
				SELECT gen_random_uuid(), organization_id, cohort_id, gen_random_uuid(), 0, 0, 'OPEN', now(), now()
				FROM economy_account, generate_series(1, 250) WHERE cohort_id = ?""", curso.cohorte().id()))
				.isEqualTo(250);

		assertThat(sweep.sweepOrganization(curso.escuela().id())).isEqualTo(250);
	}

	@Test
	void una_organizacion_que_falla_no_frena_a_las_demas() {
		Curso curso = curso();
		perderRetiro(curso.alumno());
		// Una organización sin id: recorrerla lanza.
		List<UUID> escuelas = Arrays.asList(null, curso.escuela().id());

		assertThat(new AccountSweep(() -> escuelas, accounts, cohorts, roster, lifecycle).sweep()).isEqualTo(1);
	}

	@Test
	void el_repaso_esta_programado_una_vez_por_dia() {
		assertThat(schedulers.stream().flatMap(holder -> holder.getScheduledTasks().stream()).map(Object::toString))
				.anyMatch(task -> task.contains("AccountSweepJob.closeLeftOpen"));
	}

	private AccountSweep repaso(CohortDirectory conCohortes, CohortRoster conPadron) {
		return new AccountSweep(List::of, accounts, conCohortes, conPadron, lifecycle);
	}

	/**
	 * Toma las filas de {@code sql}, arranca el repaso hasta que se frena, aprueba la reinscripción hasta que su
	 * aviso espera la cuenta, y suelta.
	 *
	 * @return cuántas cerró el repaso
	 */
	private int frenado(String sql, Curso curso, UUID inscripcion) throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		AtomicInteger pidDelFreno = new AtomicInteger();
		ExecutorService hilos = Executors.newFixedThreadPool(3);
		try {
			Future<?> freno = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList(sql, curso.cohorte().id());
				pidDelFreno.set(pid());
				tomada.countDown();
				try {
					soltar.await(30, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					throw new IllegalStateException(e);
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			Future<Integer> repaso = hilos.submit(() -> sweep.sweepOrganization(curso.escuela().id()));
			esperarBloqueos(pidDelFreno.get(), 1, repaso);
			Future<?> aprobacion = hilos.submit(() -> aprobar(curso, inscripcion));
			esperarBloqueos(pidDelFreno.get(), 2, aprobacion);
			soltar.countDown();
			freno.get(10, TimeUnit.SECONDS);
			int cerradas = repaso.get(10, TimeUnit.SECONDS);
			aprobacion.get(10, TimeUnit.SECONDS);
			return cerradas;
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	/** La conexión de la transacción en curso. */
	private int pid() {
		return jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
	}

	/**
	 * Hasta que {@code cuantas} conexiones esperan, directa o indirectamente, a la de {@code freno}, o el
	 * trabajo termina sin esperar. Las esperas de los tests que corren a la vez no cuentan.
	 */
	private void esperarBloqueos(int freno, int cuantas, Future<?> trabajo) throws InterruptedException {
		for (int i = 0; i < 200 && !trabajo.isDone(); i++) {
			// Dentro de una transacción pg_stat_activity queda congelada: sin esto no aparece una conexión abierta después.
			jdbc.execute("SELECT pg_stat_clear_snapshot()");
			if (jdbc.queryForObject("""
					WITH RECURSIVE esperan(pid) AS (
					    SELECT pid FROM pg_stat_activity WHERE ? = ANY(pg_blocking_pids(pid))
					    UNION
					    SELECT a.pid FROM pg_stat_activity a JOIN esperan e ON e.pid = ANY(pg_blocking_pids(a.pid))
					)
					SELECT COUNT(*) FROM esperan""", Integer.class, freno) >= cuantas) {
				return;
			}
			Thread.sleep(50);
		}
	}

	private Curso curso() {
		TestOrganization escuela = organizations.create();
		Economia.vidas(escuela, 3, 10);
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		RestTestClient cliente = escuela.as(Role.STUDENT);
		UUID inscripcion = Economia.validado(docente, cliente, cohorte, "1");
		return new Curso(escuela, docente, cohorte, new Alumno(escuela.user(Role.STUDENT).id(), cliente, inscripcion));
	}

	private Alumno alumno(Curso curso, String legajo) {
		Economia.Cuenta cuenta = economia.cuenta(curso.escuela(), Role.STUDENT, "Alumno" + legajo);
		return new Alumno(cuenta.id(), cuenta.client(),
				Economia.validado(curso.docente(), cuenta.client(), curso.cohorte(), legajo));
	}

	private record Curso(TestOrganization escuela, RestTestClient docente, Economia.Cohorte cohorte, Alumno alumno) {
	}

	private record Alumno(UUID id, RestTestClient cliente, UUID inscripcion) {
	}

	private void reservar(Curso curso, Alumno alumno) {
		en(curso.escuela().id(), transaction,
				() -> stakes.stakeLife(new LifeStake(curso.cohorte().id(), alumno.id(), UUID.randomUUID())));
	}

	private void perderRetiro(Alumno alumno) {
		assertThat(jdbc.update("UPDATE courses_enrollment SET active = false WHERE id = ?", alumno.inscripcion()))
				.isEqualTo(1);
	}

	private void aprobar(Curso curso, UUID inscripcion) {
		Economia.post(curso.docente(), Economia.COURSES + "/enrollments/{id}/approve", Map.of("reason", "vuelve"),
				inscripcion).expectStatus().isOk();
	}

	private Map<String, Object> cuenta(Curso curso, UUID alumno) {
		return jdbc.queryForMap("SELECT status, lives, reserved_lives, withdrawn_at_archive, updated_at"
				+ " FROM economy_account WHERE cohort_id = ? AND student_id = ?", curso.cohorte().id(), alumno);
	}
}
