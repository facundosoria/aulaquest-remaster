package com.aulaquest.economy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.aulaquest.courses.application.EnrollmentService;
import com.aulaquest.courses.domain.CoursesPermissions;
import com.aulaquest.economy.spi.ChallengeStakes;
import com.aulaquest.economy.spi.EconomyLedger;
import com.aulaquest.economy.spi.LivesPurchase;
import com.aulaquest.economy.spi.LivesReceipt;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.economy.Economia.ajuste;
import static com.aulaquest.economy.Economia.body;
import static com.aulaquest.economy.Economia.cuentaPropia;
import static com.aulaquest.economy.Economia.en;
import static com.aulaquest.economy.Economia.problema;
import static com.aulaquest.economy.Economia.saldo;
import static com.aulaquest.economy.EconomiaSpiIT.cobro;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * La cuenta se asegura al primer uso: si el evento de alta se perdió, la abre quien la necesita, solo si
 * {@code courses} dice que el alumno cursa (criterios 21 a 24). Las cuentas "perdidas" las borra o cierra
 * el test con SQL; con {@code PAR-12} en 0 vidas iniciales la cuenta recién abierta no tiene asientos.
 */
@IntegrationTest
class CuentaAseguradaIT {

	private final TestOrganizations organizations;
	private final Economia economia;
	private final EconomyLedger ledger;
	private final ChallengeStakes stakes;
	private final EnrollmentService enrollments;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	CuentaAseguradaIT(TestOrganizations organizations, AccountService accounts, RestTestClient http,
			EconomyLedger ledger, ChallengeStakes stakes, EnrollmentService enrollments, JdbcTemplate jdbc,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.economia = new Economia(accounts, http);
		this.ledger = ledger;
		this.stakes = stakes;
		this.enrollments = enrollments;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** Criterio 21. */
	@Test
	void un_alumno_validado_sin_cuenta_la_tiene_al_pedirla_o_al_usarla() {
		Curso curso = cursoSinVidas();
		borrarCuenta(curso);

		Map<String, Object> cuenta = body(cuentaPropia(curso.cliente(), curso.cohorte().id()).expectStatus().isOk());
		assertThat(saldo(cuenta)).isZero();
		assertThat(cuenta).containsEntry("lives", 0).containsEntry("status", "OPEN");
		assertThat(cuentas(curso)).isEqualTo(1);

		borrarCuenta(curso);
		LivesReceipt vidas = en(curso.escuela().id(), transaction, () -> ledger.creditPurchasedLives(
				new LivesPurchase(curso.cohorte().id(), curso.alumno(), 2, UUID.randomUUID())));
		assertThat(vidas.livesAfter()).isEqualTo(2);
		assertThat(cuentas(curso)).isEqualTo(1);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 22: cuatro primeros usos a la vez abren una sola cuenta y los cuatro pasan. */
	@Test
	void varios_primeros_usos_a_la_vez_abren_una_sola_cuenta() throws Exception {
		Curso curso = cursoSinVidas();
		borrarCuenta(curso);
		CountDownLatch largada = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(4);
		List<Object> resultados = new ArrayList<>();
		try {
			List<Future<Object>> todos = new ArrayList<>();
			for (int i = 0; i < 4; i++) {
				todos.add(hilos.submit(() -> {
					largada.await();
					try {
						return en(curso.escuela().id(), transaction, () -> ledger.creditPurchasedLives(
								new LivesPurchase(curso.cohorte().id(), curso.alumno(), 1, UUID.randomUUID())));
					} catch (RuntimeException e) {
						return e;
					}
				}));
			}
			largada.countDown();
			for (Future<Object> uno : todos) {
				resultados.add(uno.get(20, TimeUnit.SECONDS));
			}
		} finally {
			hilos.shutdownNow();
		}

		assertThat(resultados).allSatisfy(r -> assertThat(r).isInstanceOf(LivesReceipt.class));
		assertThat(cuentas(curso)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT lives FROM economy_account WHERE cohort_id = ?", Integer.class,
				curso.cohorte().id())).isEqualTo(4);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 23: pendiente, retirado o de otra cohorte, no se crea nada. */
	@Test
	void sin_cursar_no_se_abre_ninguna_cuenta() {
		Curso curso = cursoSinVidas();
		Economia.Cuenta pendiente = economia.cuenta(curso.escuela(), Role.STUDENT, "Pendiente");
		Economia.inscribir(pendiente.client(), curso.cohorte(), "2");
		Economia.Cuenta retirado = economia.cuenta(curso.escuela(), Role.STUDENT, "Retirado");
		UUID inscripcion = Economia.validado(curso.docente(), retirado.client(), curso.cohorte(), "3");
		Economia.retirar(curso.docente(), inscripcion);
		jdbc.update("DELETE FROM economy_account WHERE cohort_id = ? AND student_id = ?", curso.cohorte().id(),
				retirado.id());
		Economia.Cohorte otraCohorte = Economia.cohorteActiva(curso.docente());

		for (Economia.Cuenta quien : List.of(pendiente, retirado)) {
			problema(cuentaPropia(quien.client(), curso.cohorte().id()), 404, "not-found");
			noEncuentra(curso.escuela(), curso.cohorte().id(), quien.id());
		}
		problema(cuentaPropia(curso.cliente(), otraCohorte.id()), 404, "not-found");
		noEncuentra(curso.escuela(), otraCohorte.id(), curso.alumno());

		assertThat(cuentas(curso)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM economy_account WHERE cohort_id = ?", Integer.class,
				otraCohorte.id())).isZero();
	}

	/** Criterio 24: una cuenta cerrada por retiro de quien sigue validado se reabre; una archivada, no. */
	@Test
	void una_cuenta_cerrada_de_quien_cursa_se_reabre_y_una_archivada_no() {
		Curso curso = cursoSinVidas();
		ajuste(curso.docente(), curso.cohorte().id(), "CREDIT", 30, "CLASS_PARTICIPATION", null, List.of(curso.alumno()))
				.expectStatus().isCreated();
		cerrar(curso, "UNENROLLED");

		Map<String, Object> cuenta = body(cuentaPropia(curso.cliente(), curso.cohorte().id()).expectStatus().isOk());
		assertThat(cuenta).containsEntry("status", "OPEN").containsEntry("closedAt", null);
		assertThat(saldo(cuenta)).isEqualByComparingTo("30");

		cerrar(curso, "UNENROLLED");
		assertThat(en(curso.escuela().id(), transaction,
				() -> ledger.charge(cobro(curso.cohorte().id(), curso.alumno(), "5", UUID.randomUUID()))).balanceAfter())
				.isEqualByComparingTo("25");

		cerrar(curso, "ARCHIVED");
		assertThatThrownBy(() -> en(curso.escuela().id(), transaction,
				() -> ledger.charge(cobro(curso.cohorte().id(), curso.alumno(), "5", UUID.randomUUID()))))
				.isInstanceOfSatisfying(ProblemException.class,
						e -> assertThat(e.type()).isEqualTo(ProblemType.ACCOUNT_CLOSED));
		assertThat(body(cuentaPropia(curso.cliente(), curso.cohorte().id()).expectStatus().isOk()))
				.containsEntry("status", "ARCHIVED");
		assertThat(cuentas(curso)).isEqualTo(1);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/**
	 * Criterio 24 dentro de una transacción que ya bloqueó la cuenta: liberar una reserva (bloquea la
	 * cuenta cerrada) y después comprar vidas (reabre). Reabrir en una transacción propia esperaría el
	 * bloqueo de su propio hilo: el test falla por tiempo en vez de quedarse colgado.
	 */
	@Test
	void liberar_y_despues_mover_en_la_misma_transaccion_reabre_sin_trabarse() throws Exception {
		Curso curso = cursoSinVidas();
		cerrar(curso, "UNENROLLED");
		ExecutorService hilo = Executors.newSingleThreadExecutor();
		Object resultado;
		try {
			Future<LivesReceipt> trabajo = hilo.submit(() -> en(curso.escuela().id(), transaction, () -> {
				stakes.releaseLife(curso.cohorte().id(), curso.alumno(), UUID.randomUUID());
				return ledger.creditPurchasedLives(new LivesPurchase(curso.cohorte().id(), curso.alumno(), 1,
						UUID.randomUUID()));
			}));
			resultado = trabajo.get(10, TimeUnit.SECONDS);
		} catch (TimeoutException trabado) {
			resultado = trabado;
		} finally {
			hilo.shutdownNow();
		}

		assertThat(resultado).as("liberar y después mover en la misma transacción")
				.isInstanceOfSatisfying(LivesReceipt.class, recibo -> assertThat(recibo.livesAfter()).isEqualTo(1));
		assertThat(jdbc.queryForObject("SELECT status FROM economy_account WHERE cohort_id = ?", String.class,
				curso.cohorte().id())).isEqualTo("OPEN");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/**
	 * Un primer uso mientras un retiro está a medio confirmar: el retiro tiene la cohorte bloqueada y el
	 * alumno todavía figura validado. El primer uso espera a que el retiro termine, lo ve, y no abre la
	 * cuenta de un retirado (el oyente del retiro ya pasó y no encontró nada que cerrar).
	 */
	@Test
	void el_primer_uso_espera_al_retiro_en_curso_y_no_abre_la_cuenta_del_retirado() throws Exception {
		TestOrganization escuela = organizations.create();
		Economia.vidas(escuela, 0, 10);
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		RestTestClient alumno = escuela.as(Role.STUDENT);
		UUID inscripcion = Economia.validado(docente, alumno, cohorte, "1");
		UUID alumnoId = escuela.user(Role.STUDENT).id();
		assertThat(jdbc.update("DELETE FROM economy_account WHERE cohort_id = ?", cohorte.id())).isEqualTo(1);
		AuthenticatedUser elDocente = new AuthenticatedUser(escuela.user(Role.PROFESSOR).id(), escuela.id(),
				UUID.randomUUID(), "PROFESSOR", Set.of(CoursesPermissions.ENROLLMENTS_WRITE), false);
		CountDownLatch retiroHecho = new CountDownLatch(1);
		CountDownLatch confirmar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			Future<?> retiro = hilos.submit(() -> TenantScope.run(escuela.id(), () -> transaction.executeWithoutResult(tx -> {
				enrollments.withdraw(elDocente, inscripcion, "baja");
				retiroHecho.countDown();
				esperar(confirmar);
			})));
			assertThat(retiroHecho.await(10, TimeUnit.SECONDS)).isTrue();
			Future<Integer> primerUso = hilos.submit(() -> cuentaPropia(alumno, cohorte.id()).returnResult(String.class)
					.getStatus().value());
			esperarUnBloqueo(primerUso);
			assertThat(primerUso.isDone()).as("el primer uso espera al retiro").isFalse();
			confirmar.countDown();
			retiro.get(10, TimeUnit.SECONDS);

			assertThat(primerUso.get(10, TimeUnit.SECONDS)).isEqualTo(404);
		} finally {
			confirmar.countDown();
			hilos.shutdownNow();
		}
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM economy_account WHERE cohort_id = ? AND student_id = ?",
				Integer.class, cohorte.id(), alumnoId)).isZero();
	}

	/** Hasta que alguien espera un bloqueo en la base, o el trabajo termina (sin el bloqueo, no espera). */
	private void esperarUnBloqueo(Future<?> trabajo) throws InterruptedException {
		for (int i = 0; i < 200 && !trabajo.isDone(); i++) {
			if (jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
					+ " AND wait_event_type = 'Lock'", Integer.class) > 0) {
				return;
			}
			Thread.sleep(50);
		}
	}

	private static void esperar(CountDownLatch latch) {
		try {
			if (!latch.await(20, TimeUnit.SECONDS)) {
				throw new IllegalStateException("Nadie dio la señal");
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}

	/** Un alumno validado en una organización con {@code PAR-12} en 0 vidas iniciales (y hasta 10). */
	private Curso cursoSinVidas() {
		TestOrganization escuela = organizations.create();
		Economia.vidas(escuela, 0, 10);
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		RestTestClient alumno = escuela.as(Role.STUDENT);
		Economia.validado(docente, alumno, cohorte, "1");
		return new Curso(escuela, docente, cohorte, escuela.user(Role.STUDENT).id(), alumno);
	}

	private record Curso(TestOrganization escuela, RestTestClient docente, Economia.Cohorte cohorte, UUID alumno,
			RestTestClient cliente) {
	}

	/** Como si el evento de alta se hubiera perdido: la cuenta sin asientos desaparece. */
	private void borrarCuenta(Curso curso) {
		assertThat(jdbc.update("DELETE FROM economy_account WHERE cohort_id = ? AND student_id = ?", curso.cohorte().id(),
				curso.alumno())).isEqualTo(1);
	}

	/** Como si hubiera llegado un retiro o un archivo que {@code courses} no confirma. */
	private void cerrar(Curso curso, String estado) {
		jdbc.update("UPDATE economy_account SET status = ?, closed_at = now() WHERE cohort_id = ? AND student_id = ?",
				estado, curso.cohorte().id(), curso.alumno());
	}

	private int cuentas(Curso curso) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM economy_account WHERE cohort_id = ?", Integer.class,
				curso.cohorte().id());
	}

	private void noEncuentra(TestOrganization escuela, UUID cohortId, UUID alumno) {
		assertThatThrownBy(() -> en(escuela.id(), transaction,
				() -> ledger.charge(cobro(cohortId, alumno, "1", UUID.randomUUID()))))
				.isInstanceOfSatisfying(ProblemException.class, e -> assertThat(e.type()).isEqualTo(ProblemType.NOT_FOUND));
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM economy_account WHERE cohort_id = ? AND student_id = ?",
				Integer.class, cohortId, alumno)).isZero();
	}
}
