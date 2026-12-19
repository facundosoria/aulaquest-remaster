package com.aulaquest.economy;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.aulaquest.courses.spi.event.StudentEnrolled;
import com.aulaquest.courses.spi.event.StudentUnenrolled;
import com.aulaquest.economy.spi.ChallengeScope;
import com.aulaquest.economy.spi.EconomyLedger;
import com.aulaquest.economy.spi.ItemDelivery;
import com.aulaquest.economy.spi.ItemKind;
import com.aulaquest.economy.spi.LivesPurchase;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.economy.Economia.BASE;
import static com.aulaquest.economy.Economia.ajuste;
import static com.aulaquest.economy.Economia.body;
import static com.aulaquest.economy.Economia.cuentaPropia;
import static com.aulaquest.economy.Economia.en;
import static com.aulaquest.economy.Economia.get;
import static com.aulaquest.economy.Economia.items;
import static com.aulaquest.economy.Economia.problema;
import static com.aulaquest.economy.Economia.saldo;
import static org.assertj.core.api.Assertions.assertThat;

/** La cuenta de cada alumno: se abre al validarlo, se cierra al retirarlo o archivar, se reabre al volver (criterios 1 a 4). */
@IntegrationTest
public class CuentasEconomiaIT {

	private final TestOrganizations organizations;
	private final Economia economia;
	private final JdbcTemplate jdbc;
	private final Saboteador saboteador;
	private final EconomyLedger ledger;
	private final ApplicationEventPublisher events;
	private final TransactionTemplate transaction;

	@Autowired
	CuentasEconomiaIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, JdbcTemplate jdbc,
			Saboteador saboteador, EconomyLedger ledger, ApplicationEventPublisher events,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.economia = new Economia(accounts, http);
		this.jdbc = jdbc;
		this.saboteador = saboteador;
		this.ledger = ledger;
		this.events = events;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** Criterio 1: las vidas iniciales son las de {@code PAR-12} de su organización. */
	@Test
	void al_aprobar_la_inscripcion_la_cuenta_abre_con_las_vidas_de_par_12() {
		TestOrganization escuela = organizations.create();
		Economia.vidas(escuela, 2, 5);
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		RestTestClient alumno = escuela.as(Role.STUDENT);
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		Economia.validado(docente, alumno, cohorte, "100");

		assertThat(cuentasDe(cohorte)).isEqualTo(1);
		Map<String, Object> cuenta = body(cuentaPropia(alumno, cohorte.id()).expectStatus().isOk());
		assertThat(saldo(cuenta)).isZero();
		assertThat(cuenta).containsEntry("lives", 2).containsEntry("maxLives", 5).containsEntry("reservedLives", 0)
				.containsEntry("status", "OPEN");
		List<Map<String, Object>> vidas = items(get(alumno, BASE + "/accounts/me/life-movements", cohorte.id())
				.expectStatus().isOk());
		assertThat(vidas).singleElement().satisfies(asiento -> assertThat(asiento)
				.containsEntry("type", "INITIAL_CREDIT").containsEntry("quantity", 2).containsEntry("livesAfter", 2));
		// El docente la ve en la lista de la cohorte, con el legajo y el nombre que da courses.
		assertThat(items(get(docente, BASE + "/accounts", cohorte.id()).expectStatus().isOk())).singleElement()
				.satisfies(fila -> assertThat(fila).containsEntry("studentId", escuela.user(Role.STUDENT).id().toString())
						.containsEntry("studentNumber", "100").containsEntry("lives", 2));
		EconomyInvariants.assertHold(jdbc, cohorte.id());
	}

	/** Criterio 2: retirado, la cuenta se cierra; vuelve, la misma se reabre con lo que tenía y sin asiento. */
	@Test
	void retirar_cierra_la_cuenta_y_volver_la_reabre_igual() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		RestTestClient alumno = escuela.as(Role.STUDENT);
		UUID alumnoId = escuela.user(Role.STUDENT).id();
		Economia.Cuenta otra = economia.cuenta(escuela, Role.STUDENT, "Otra");
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		UUID inscripcion = Economia.validado(docente, alumno, cohorte, "1");
		Economia.validado(docente, otra.client(), cohorte, "2");
		ajuste(docente, cohorte.id(), "CREDIT", 80, "CLASS_PARTICIPATION", null, List.of(alumnoId))
				.expectStatus().isCreated();

		Economia.retirar(docente, inscripcion);

		assertThat(body(get(docente, BASE + "/accounts/{studentId}", cohorte.id(), alumnoId).expectStatus().isOk()))
				.containsEntry("status", "UNENROLLED").containsKey("closedAt");
		Map<String, Object> ajuste = body(ajuste(docente, cohorte.id(), "CREDIT", 10, "CLASS_PARTICIPATION", null,
				List.of(alumnoId, otra.id())).expectStatus().isCreated());
		assertThat(ajuste.get("skipped")).isEqualTo(List.of(Map.of("studentId", alumnoId.toString(), "reason",
				"ACCOUNT_CLOSED")));
		// Retirado, ya no cursa: su cuenta no existe para él, y preguntar no la reabre.
		problema(cuentaPropia(alumno, cohorte.id()), 404, "not-found");
		problema(get(alumno, BASE + "/accounts/me/coin-movements", cohorte.id()), 404, "not-found");

		Economia.validado(docente, alumno, cohorte, "1");

		Map<String, Object> cuenta = body(cuentaPropia(alumno, cohorte.id()).expectStatus().isOk());
		assertThat(saldo(cuenta)).isEqualByComparingTo("80");
		assertThat(cuenta).containsEntry("lives", 3).containsEntry("status", "OPEN").containsEntry("closedAt", null);
		assertThat(cuentasDe(cohorte)).isEqualTo(2);
		assertThat(asientos("economy_coin_entry", cohorte)).isEqualTo(2);
		assertThat(asientos("economy_life_entry", cohorte)).isEqualTo(2);
		EconomyInvariants.assertHold(jdbc, cohorte.id());
	}

	/** Criterio 3. */
	@Test
	void archivar_la_cohorte_cierra_todas_las_cuentas_para_siempre() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		RestTestClient alumno = escuela.as(Role.STUDENT);
		UUID alumnoId = escuela.user(Role.STUDENT).id();
		Economia.Cuenta otra = economia.cuenta(escuela, Role.STUDENT, "Otra");
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		UUID una = Economia.validado(docente, alumno, cohorte, "1");
		UUID dos = Economia.validado(docente, otra.client(), cohorte, "2");

		Economia.archivar(docente, cohorte, una, dos);

		assertThat(jdbc.queryForList("SELECT status FROM economy_account WHERE cohort_id = ?", String.class,
				cohorte.id())).containsExactly("ARCHIVED", "ARCHIVED");
		assertThat(body(cuentaPropia(alumno, cohorte.id()).expectStatus().isOk())).containsEntry("status", "ARCHIVED");
		problema(ajuste(docente, cohorte.id(), "CREDIT", 10, "CLASS_PARTICIPATION", null, List.of(alumnoId)), 409,
				"conflict");
		problema(ajuste(escuela.as(Role.ADMIN), cohorte.id(), "CREDIT", 10, "CLASS_PARTICIPATION", null,
				List.of(alumnoId)), 409, "conflict");
		assertThat(jdbc.queryForList("SELECT status FROM economy_account WHERE cohort_id = ?", String.class,
				cohorte.id())).containsOnly("ARCHIVED");
		EconomyInvariants.assertHold(jdbc, cohorte.id());
	}

	/**
	 * Criterio 3 con un retirado: su cuenta queda archivada, pero él ya no la ve, como en el viejo (la
	 * cuenta tenía que estar activa al archivar). Quien cursaba al archivar la sigue viendo.
	 */
	@Test
	void el_retirado_no_ve_su_cuenta_despues_del_archivo() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		RestTestClient alumno = escuela.as(Role.STUDENT);
		Economia.Cuenta otra = economia.cuenta(escuela, Role.STUDENT, "Otra");
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		UUID retirada = Economia.validado(docente, alumno, cohorte, "1");
		UUID sigue = Economia.validado(docente, otra.client(), cohorte, "2");
		Economia.retirar(docente, retirada);

		Economia.archivar(docente, cohorte, sigue);

		assertThat(jdbc.queryForList("SELECT status FROM economy_account WHERE cohort_id = ?", String.class,
				cohorte.id())).containsOnly("ARCHIVED");
		problema(cuentaPropia(alumno, cohorte.id()), 404, "not-found");
		problema(get(alumno, BASE + "/accounts/me/coin-movements", cohorte.id()), 404, "not-found");
		problema(get(alumno, BASE + "/accounts/me/items", cohorte.id()), 404, "not-found");
		assertThat(body(cuentaPropia(otra.client(), cohorte.id()).expectStatus().isOk())).containsEntry("status",
				"ARCHIVED");
		// El personal la sigue viendo.
		assertThat(body(get(docente, BASE + "/accounts/{studentId}", cohorte.id(), escuela.user(Role.STUDENT).id())
				.expectStatus().isOk())).containsEntry("status", "ARCHIVED");
		EconomyInvariants.assertHold(jdbc, cohorte.id());
	}

	/**
	 * Decisión 117: los movimientos, el inventario y las cuentas de la cohorte, del más nuevo al más
	 * viejo.
	 */
	@Test
	void los_listados_van_del_mas_nuevo_al_mas_viejo() {
		TestOrganization escuela = organizations.create();
		Economia.vidas(escuela, 1, 10);
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		RestTestClient alumno = escuela.as(Role.STUDENT);
		UUID alumnoId = escuela.user(Role.STUDENT).id();
		Economia.Cuenta despues = economia.cuenta(escuela, Role.STUDENT, "Despues");
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		Economia.validado(docente, alumno, cohorte, "1");
		Economia.validado(docente, despues.client(), cohorte, "2");
		for (int monto : List.of(10, 20, 30)) {
			ajuste(docente, cohorte.id(), "CREDIT", monto, "CLASS_PARTICIPATION", null, List.of(alumnoId))
					.expectStatus().isCreated();
		}
		en(escuela.id(), transaction, () -> ledger.creditPurchasedLives(new LivesPurchase(cohorte.id(), alumnoId, 1,
				UUID.randomUUID())));
		for (String nombre : List.of("Primero", "Segundo")) {
			en(escuela.id(), transaction, () -> ledger.deliverItem(new ItemDelivery(cohorte.id(), alumnoId,
					UUID.randomUUID(), ItemKind.SHIELD, nombre, 1, null, null, ChallengeScope.ALL, false, null)));
		}

		assertThat(items(get(alumno, BASE + "/accounts/me/coin-movements", cohorte.id()).expectStatus().isOk()))
				.extracting(m -> m.get("amount")).containsExactly(30.0, 20.0, 10.0);
		assertThat(items(get(alumno, BASE + "/accounts/me/life-movements", cohorte.id()).expectStatus().isOk()))
				.extracting(m -> m.get("type")).containsExactly("PURCHASE_CREDIT", "INITIAL_CREDIT");
		assertThat(items(get(alumno, BASE + "/accounts/me/items", cohorte.id()).expectStatus().isOk()))
				.extracting(m -> m.get("name")).containsExactly("Segundo", "Primero");
		assertThat(items(get(docente, BASE + "/accounts", cohorte.id()).expectStatus().isOk()))
				.extracting(m -> m.get("studentId")).containsExactly(despues.id().toString(), alumnoId.toString());
	}

	/** Criterio 4, y la parte de cuentas del 20. */
	@Test
	void cada_uno_ve_solo_lo_suyo() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		RestTestClient alumno = escuela.as(Role.STUDENT);
		Economia.Cuenta otro = economia.cuenta(escuela, Role.STUDENT, "Otro");
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		Economia.Cohorte ajena = Economia.cohorteActiva(docente);
		Economia.validado(docente, alumno, cohorte, "1");
		Economia.validado(docente, otro.client(), cohorte, "2");

		problema(cuentaPropia(alumno, ajena.id()), 404, "not-found");
		problema(get(alumno, BASE + "/accounts/{studentId}", cohorte.id(), otro.id()), 403, "forbidden");
		problema(get(alumno, BASE + "/accounts", cohorte.id()), 403, "forbidden");
		// Un docente sin papel en la cohorte y un gestor del sistema sin papel no ven la lista; el administrador sí.
		problema(get(economia.cuenta(escuela, Role.PROFESSOR, "Ajeno").client(), BASE + "/accounts", cohorte.id()), 403,
				"forbidden");
		problema(get(escuela.as(Role.GESTOR), BASE + "/accounts", cohorte.id()), 403, "forbidden");
		assertThat(items(get(escuela.as(Role.ADMIN), BASE + "/accounts", cohorte.id()).expectStatus().isOk())).hasSize(2);
		problema(get(docente, BASE + "/accounts/{studentId}", cohorte.id(), UUID.randomUUID()), 404, "not-found");

		// Otra organización: la cohorte no existe para nadie de ella.
		TestOrganization otraEscuela = organizations.create();
		problema(cuentaPropia(otraEscuela.as(Role.STUDENT), cohorte.id()), 404, "not-found");
		problema(get(otraEscuela.as(Role.ADMIN), BASE + "/accounts", cohorte.id()), 404, "not-found");
		problema(get(otraEscuela.as(Role.ADMIN), BASE + "/accounts/{studentId}", cohorte.id(), otro.id()), 404,
				"not-found");
	}

	/**
	 * Riesgos del plan: otro oyente de {@code StudentEnrolled} que lanza después del commit no le
	 * devuelve un error a quien aprobó, ni impide que {@code economy} abra la cuenta.
	 */
	@Test
	void un_oyente_que_lanza_no_rompe_la_aprobacion() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		saboteador.romper(cohorte.id());

		Economia.validado(docente, escuela.as(Role.STUDENT), cohorte, "1");

		assertThat(cuentasDe(cohorte)).isEqualTo(1);
		assertThat(saboteador.lanzo(cohorte.id())).isTrue();
	}

	/**
	 * Decisión 120: si el oyente de {@code economy} falla, no lanza: registra el evento con sus ids y
	 * sigue. Un evento sin organización hace fallar el oyente antes de tocar nada.
	 */
	@Test
	@ExtendWith(OutputCaptureExtension.class)
	void si_el_oyente_de_economy_falla_lo_registra_y_no_lanza(CapturedOutput salida) {
		UUID cohorte = UUID.randomUUID();
		UUID inscripcion = UUID.randomUUID();

		transaction.executeWithoutResult(tx -> events.publishEvent(new StudentUnenrolled(null, cohorte, UUID.randomUUID(),
				inscripcion, java.time.Instant.now())));

		assertThat(salida.getAll()).contains("economy no pudo procesar").contains(cohorte.toString())
				.contains(inscripcion.toString()).doesNotContain("afterCompletion threw exception");
	}

	private int cuentasDe(Economia.Cohorte cohorte) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM economy_account WHERE cohort_id = ?", Integer.class, cohorte.id());
	}

	private int asientos(String tabla, Economia.Cohorte cohorte) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM " + tabla + " e JOIN economy_account a ON a.id = e.account_id"
				+ " WHERE a.cohort_id = ?", Integer.class, cohorte.id());
	}

	/** Otro módulo cuyo oyente de {@code StudentEnrolled} falla en las cohortes que se le marcan. */
	public static final class Saboteador {

		private final Set<UUID> marcadas = ConcurrentHashMap.newKeySet();
		private final Set<UUID> lanzadas = ConcurrentHashMap.newKeySet();

		@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
		public void on(StudentEnrolled event) {
			if (marcadas.contains(event.cohortId())) {
				lanzadas.add(event.cohortId());
				throw new IllegalStateException("Un oyente de prueba que falla");
			}
		}

		void romper(UUID cohortId) {
			marcadas.add(cohortId);
		}

		boolean lanzo(UUID cohortId) {
			return lanzadas.contains(cohortId);
		}
	}
}
