package com.aulaquest.roadmap;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.roadmap.spi.XpCredit;
import com.aulaquest.roadmap.spi.XpCredits;
import com.aulaquest.roadmap.spi.XpReceipt;
import com.aulaquest.roadmap.spi.XpSource;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** {@code roadmap.spi.XpCredits} (criterio 20 y la parte del {@code spi} del 27). */
@IntegrationTest
class XpCreditsIT {

	private final TestOrganizations organizations;
	private final Desafios desafios;
	private final XpCredits credits;
	private final TransactionTemplate transaction;
	private final JdbcTemplate jdbc;

	@Autowired
	XpCreditsIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, XpCredits credits,
			PlatformTransactionManager transactions, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.desafios = new Desafios(accounts, http);
		this.credits = credits;
		this.transaction = new TransactionTemplate(transactions);
		this.jdbc = jdbc;
	}

	@Test
	void la_misma_referencia_acredita_una_vez_y_con_otros_datos_es_409() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID cohorte = curso.cohorte().id();
		UUID referencia = UUID.randomUUID();
		XpCredit cincuenta = new XpCredit(cohorte, curso.alumnoId(), XpSource.MARKET_CHEST, referencia, 50);

		XpReceipt primero = acreditar(escuela, cincuenta);
		XpReceipt segundo = acreditar(escuela, cincuenta);

		assertThat(primero.repeated()).isFalse();
		assertThat(primero.totalXp()).isEqualTo(50);
		assertThat(segundo).isEqualTo(new XpReceipt(primero.creditId(), 50, true));
		assertThat(creditos(referencia)).containsExactly(Map.of("cohort_id", cohorte, "student_id", curso.alumnoId(),
				"source", "MARKET_CHEST", "xp", 50));

		Desafios.Cuenta otro = desafios.cuenta(escuela, Role.STUDENT, "Otro");
		Desafios.validado(curso.docente(), otro.client(), curso.cohorte(), "O-1");
		Desafios.Cohorte otraCohorte = Desafios.cohorteActiva(curso.docente());
		Desafios.validado(curso.docente(), curso.alumno(), otraCohorte, "L-2");
		for (XpCredit distinto : List.of(new XpCredit(cohorte, curso.alumnoId(), XpSource.MARKET_CHEST, referencia, 51),
				new XpCredit(cohorte, otro.id(), XpSource.MARKET_CHEST, referencia, 50),
				new XpCredit(otraCohorte.id(), curso.alumnoId(), XpSource.MARKET_CHEST, referencia, 50))) {
			assertThatThrownBy(() -> acreditar(escuela, distinto)).isInstanceOfSatisfying(ProblemException.class,
					e -> assertThat(e.type()).isEqualTo(ProblemType.XP_CREDIT_MISMATCH));
		}
		assertThat(creditos(referencia)).hasSize(1);
	}

	@Test
	void la_xp_va_de_1_a_1000000_y_el_alumno_tiene_que_cursar() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID cohorte = curso.cohorte().id();

		for (int xp : new int[] {0, -1, 1_000_001}) {
			assertThatThrownBy(() -> acreditar(escuela, credito(cohorte, curso.alumnoId(), xp)))
					.isInstanceOf(IllegalArgumentException.class);
		}
		assertThatThrownBy(() -> acreditar(escuela, new XpCredit(cohorte, curso.alumnoId(), null, UUID.randomUUID(), 5)))
				.isInstanceOf(IllegalArgumentException.class);
		assertThat(acreditar(escuela, credito(cohorte, curso.alumnoId(), 1)).totalXp()).isEqualTo(1);
		assertThat(acreditar(escuela, credito(cohorte, curso.alumnoId(), 1_000_000)).totalXp()).isEqualTo(1_000_001);

		Desafios.Cuenta pendiente = desafios.cuenta(escuela, Role.STUDENT, "Pendiente");
		Desafios.inscribir(pendiente.client(), curso.cohorte(), "P-1");
		for (UUID noCursa : List.of(pendiente.id(), escuela.user(Role.PROFESSOR).id(), UUID.randomUUID())) {
			assertThatThrownBy(() -> acreditar(escuela, credito(cohorte, noCursa, 5)))
					.isInstanceOfSatisfying(ProblemException.class,
							e -> assertThat(e.type()).isEqualTo(ProblemType.STUDENT_NOT_ENROLLED));
		}
	}

	/** Fuera de una transacción, sin organización, o con una cohorte de otra organización (criterio 27). */
	@Test
	void sin_transaccion_sin_organizacion_o_con_otra_organizacion_no_acredita() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		XpCredit credito = credito(curso.cohorte().id(), curso.alumnoId(), 5);

		assertThatThrownBy(() -> TenantScope.run(escuela.id(), () -> credits.credit(credito)))
				.isInstanceOf(IllegalTransactionStateException.class);
		assertThatThrownBy(() -> transaction.execute(status -> credits.credit(credito)))
				.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> acreditar(organizations.create(), credito)).isInstanceOfSatisfying(
				ProblemException.class, e -> assertThat(e.type()).isEqualTo(ProblemType.NOT_FOUND));

		// Deshecha la transacción de quien llama, no queda nada; la misma referencia después se acredita.
		TenantScope.run(escuela.id(), () -> transaction.executeWithoutResult(status -> {
			credits.credit(credito);
			status.setRollbackOnly();
		}));
		assertThat(creditos(credito.referenceId())).isEmpty();
		assertThat(acreditar(escuela, credito).repeated()).isFalse();
		assertThat(creditos(credito.referenceId())).hasSize(1);
	}

	/**
	 * Dos créditos de la misma referencia a la vez, sin el bloqueo que pone quien llama: el primero guarda y no confirma
	 * hasta que el segundo está esperando en el único (lo dice {@code pg_stat_activity}). El segundo choca contra el
	 * único y su transacción se deshace: la XP no se suma dos veces.
	 */
	@Test
	void dos_creditos_de_la_misma_referencia_a_la_vez_dejan_uno() throws Exception {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		XpCredit credito = credito(curso.cohorte().id(), curso.alumnoId(), 70);
		CountDownLatch guardado = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);

		CompletableFuture<XpReceipt> primero = CompletableFuture.supplyAsync(() -> TenantScope.call(escuela.id(),
				() -> transaction.execute(status -> {
					XpReceipt recibo = credits.credit(credito);
					guardado.countDown();
					esperar(soltar);
					return recibo;
				})));
		assertThat(guardado.await(10, TimeUnit.SECONDS)).isTrue();
		CompletableFuture<Object> segundo = CompletableFuture.supplyAsync(() -> {
			try {
				return acreditar(escuela, credito);
			} catch (RuntimeException e) {
				return e;
			}
		});
		esperarHasta(() -> jdbc.queryForObject("select count(*) from pg_stat_activity where datname = current_database()"
				+ " and wait_event_type = 'Lock'", Integer.class) > 0);
		soltar.countDown();

		assertThat(primero.get(10, TimeUnit.SECONDS).repeated()).isFalse();
		assertThat(segundo.get(10, TimeUnit.SECONDS)).isInstanceOf(DataIntegrityViolationException.class);
		assertThat(creditos(credito.referenceId())).hasSize(1);
		// Con la referencia ya confirmada, el mismo pedido es repetido.
		assertThat(acreditar(escuela, credito).repeated()).isTrue();
	}

	private static void esperar(CountDownLatch latch) {
		try {
			if (!latch.await(10, TimeUnit.SECONDS)) {
				throw new AssertionError("Nadie soltó el primer crédito");
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}

	private static void esperarHasta(BooleanSupplier condicion) throws InterruptedException {
		Instant limite = Instant.now().plus(Duration.ofSeconds(10));
		while (!condicion.getAsBoolean()) {
			if (Instant.now().isAfter(limite)) {
				throw new AssertionError("El segundo crédito no llegó a esperar el único");
			}
			Thread.sleep(20);
		}
	}

	private XpReceipt acreditar(TestOrganization organizacion, XpCredit credito) {
		return TenantScope.call(organizacion.id(), () -> transaction.execute(status -> credits.credit(credito)));
	}

	private static XpCredit credito(UUID cohorte, UUID alumno, int xp) {
		return new XpCredit(cohorte, alumno, XpSource.MARKET_CHEST, UUID.randomUUID(), xp);
	}

	private List<Map<String, Object>> creditos(UUID referencia) {
		return jdbc.queryForList("SELECT cohort_id, student_id, source, xp FROM roadmap_xp_credit WHERE reference_id = ?",
				referencia);
	}
}
