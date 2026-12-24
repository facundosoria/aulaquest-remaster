package com.aulaquest.challenges;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.application.GradeCorrector;
import com.aulaquest.economy.EconomyInvariants;
import com.aulaquest.economy.spi.Charge;
import com.aulaquest.economy.spi.ChargeKind;
import com.aulaquest.economy.spi.EconomyLedger;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.challenges.Correcciones.docente;
import static com.aulaquest.challenges.Correcciones.id;
import static com.aulaquest.challenges.Correcciones.pedido;
import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;

/** Corregir a la vez que otra cosa, con hilos y transacciones reales (criterios 18 a 20). */
@IntegrationTest
class CorregirConcurrenteIT {

	private static final String RESULTADO = "SELECT id FROM challenges_result WHERE challenge_id = ? FOR UPDATE";
	private static final String CUENTA = "SELECT id FROM economy_account WHERE cohort_id = ? FOR UPDATE";

	private final TestOrganizations organizations;
	private final DesafiosIT.Contenido contenido;
	private final EconomyLedger ledger;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	private final Correcciones notas;

	@Autowired
	CorregirConcurrenteIT(TestOrganizations organizations, DesafiosIT.Contenido contenido, GradeCorrector corrector,
			EconomyLedger ledger, JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.contenido = contenido;
		this.ledger = ledger;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
		this.notas = new Correcciones(corrector, jdbc, transactions);
	}

	@Test
	void el_mismo_pedido_dos_veces_a_la_vez_deja_un_cambio_y_la_misma_respuesta() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("coins", 100), 70);
		UUID a = id(intentar(curso.alumno(), desafio));
		GradeCorrector.Command pedido = pedido(0, "40");

		List<Object> hechos = notas.enFila(RESULTADO, desafio, () -> notas.corregir(curso, docente(curso), a, pedido),
				() -> notas.corregir(curso, docente(curso), a, pedido));

		assertThat(hechos.get(1)).usingRecursiveComparison()
				.withComparatorForType(BigDecimal::compareTo, BigDecimal.class).isEqualTo(hechos.get(0));
		assertThat(notas.revisiones(a)).isEqualTo(1);
		assertThat(notas.saldo(curso)).isEqualTo("0.00");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void de_dos_docentes_que_parten_de_la_misma_revision_gana_uno() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("coins", 100), 70);
		UUID a = id(intentar(curso.alumno(), desafio));

		List<Object> hechos = notas.enFila(RESULTADO, desafio, () -> notas.corregir(curso, docente(curso), a, pedido(0, "40")),
				() -> notas.corregir(curso, docente(curso), a, pedido(0, "90")));

		assertThat(hechos.get(0)).isInstanceOf(GradeCorrector.Correction.class);
		assertThat(hechos.get(1)).isInstanceOfSatisfying(ProblemException.class, e -> {
			assertThat(e.type()).isEqualTo(ProblemType.CONFLICT);
			assertThat(e.properties()).containsEntry("revision", 1);
		});
		assertThat(notas.intento(a)).containsEntry("score", "40.00").containsEntry("revision", 1);
	}

	/** El gasto llega primero a la cuenta: la corrección saca lo que quedó, sin saldo negativo. */
	@Test
	void gastar_mientras_se_corrige_no_deja_el_saldo_negativo() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID a = id(intentar(curso.alumno(), publicado(curso, contenido, Map.of("coins", 100), 70)));

		List<Object> hechos = notas.enFila(CUENTA, curso.cohorte().id(), () -> {
			TenantScope.run(curso.escuela().id(), () -> transaction.executeWithoutResult(tx -> ledger.charge(new Charge(
					curso.cohorte().id(), curso.alumnoId(), new BigDecimal("80"), ChargeKind.PURCHASE, UUID.randomUUID(),
					"compra"))));
			return "gastado";
		}, () -> notas.corregir(curso, a, "40"));

		assertThat(((GradeCorrector.Correction) hechos.get(1)).coinsNotRecovered()).isEqualByComparingTo("80");
		assertThat(notas.saldo(curso)).isEqualTo("0.00");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** La corrección llega primero: el cierre del otro intento decide con la nota nueva. */
	@Test
	void si_se_corrige_antes_de_que_cierre_otro_intento_ese_paga_y_el_resultado_coincide() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("coins", 100), 70, 90);
		UUID a = id(intentar(curso.alumno(), desafio));
		UUID b = Desafios.id(abrir(curso.alumno(), desafio).expectStatus().isCreated());

		List<Object> hechos = notas.enFila(RESULTADO, desafio, () -> notas.corregir(curso, a, "40"),
				() -> body(entregar(curso.alumno(), b).expectStatus().isOk()));

		assertThat(hechos.get(1)).isInstanceOfSatisfying(Map.class,
				cerrado -> assertThat(cerrado.get("coinsAwarded")).isEqualTo(100));
		assertThat(notas.resultado(desafio)).containsEntry("status", "PASSED").containsEntry("score", "90.00");
		assertThat(notas.saldo(curso)).isEqualTo("100.00");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** El cierre llega primero: la corrección ve el otro intento aprobado y el resultado sigue aprobado. */
	@Test
	void si_el_otro_intento_cierra_antes_la_correccion_lo_cuenta() throws Exception {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("coins", 100), 70, 90);
		UUID a = id(intentar(curso.alumno(), desafio));
		UUID b = Desafios.id(abrir(curso.alumno(), desafio).expectStatus().isCreated());

		List<Object> hechos = notas.enFila(RESULTADO, desafio, () -> body(entregar(curso.alumno(), b).expectStatus().isOk()),
				() -> notas.corregir(curso, a, "40"));

		GradeCorrector.Correction correccion = (GradeCorrector.Correction) hechos.get(1);
		assertThat(correccion.otherPassedAttempt()).isTrue();
		assertThat(notas.resultado(desafio)).containsEntry("status", "PASSED").containsEntry("counted_attempt_id", b);
		assertThat(notas.saldo(curso)).isEqualTo("0.00");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}
}
