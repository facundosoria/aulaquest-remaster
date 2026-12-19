package com.aulaquest.economy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.economy.spi.EconomyLedger;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.economy.Economia.BASE;
import static com.aulaquest.economy.Economia.ajuste;
import static com.aulaquest.economy.Economia.anular;
import static com.aulaquest.economy.Economia.body;
import static com.aulaquest.economy.Economia.en;
import static com.aulaquest.economy.Economia.get;
import static com.aulaquest.economy.Economia.items;
import static com.aulaquest.economy.Economia.list;
import static com.aulaquest.economy.Economia.problema;
import static com.aulaquest.economy.EconomiaSpiIT.cobro;
import static org.assertj.core.api.Assertions.assertThat;

/** El ajuste manual del docente y su anulación (criterios 11 a 16). */
@IntegrationTest
class AjustesIT {

	private final TestOrganizations organizations;
	private final Economia economia;
	private final EconomyLedger ledger;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	AjustesIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, EconomyLedger ledger,
			JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.economia = new Economia(accounts, http);
		this.ledger = ledger;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** Criterio 11: si un saldo pasaría el máximo, el ajuste no se aplica a nadie. */
	@Test
	void un_saldo_que_pasaria_el_maximo_frena_todo_el_ajuste() {
		Curso curso = curso();
		Economia.llenar(jdbc, curso.cohorte().id(), curso.alumno(), "9999999999.00");
		UUID grantId = UUID.randomUUID();

		problema(ajuste(curso.docente(), curso.cohorte().id(), grantId, "CREDIT", 1, "CLASS_PARTICIPATION", null,
				List.of(curso.otro().id(), curso.alumno())), 409, "balance-limit");

		assertThat(saldo(curso, curso.alumno())).isEqualTo("9999999999.00");
		assertThat(saldo(curso, curso.otro().id())).isEqualTo("0.00");
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM economy_coin_grant WHERE id = ?", Integer.class, grantId))
				.isZero();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 12. */
	@Test
	void el_docente_da_monedas_a_dos_alumnos_y_repetir_el_pedido_no_las_duplica() {
		Curso curso = curso();
		UUID grantId = UUID.randomUUID();
		List<UUID> alumnos = List.of(curso.alumno(), curso.otro().id());

		Map<String, Object> hecho = body(ajuste(curso.docente(), curso.cohorte().id(), grantId, "CREDIT", 50,
				"CLASS_PARTICIPATION", null, alumnos).expectStatus().isCreated());
		Map<String, Object> repetido = body(ajuste(curso.docente(), curso.cohorte().id(), grantId, "CREDIT", 50,
				"CLASS_PARTICIPATION", null, List.of(curso.otro().id(), curso.alumno())).expectStatus().isOk());

		assertThat(hecho.get("skipped")).isEqualTo(List.of());
		assertThat(aplicados(hecho)).hasSize(2);
		assertThat(aplicados(repetido)).containsExactlyInAnyOrderElementsOf(aplicados(hecho));
		List<Map<String, Object>> movimientos = items(get(curso.escuela().as(Role.STUDENT),
				BASE + "/accounts/me/coin-movements", curso.cohorte().id()).expectStatus().isOk());
		assertThat(movimientos).singleElement().satisfies(m -> assertThat(m).containsEntry("type", "MANUAL_GRANT_CREDIT")
				.containsEntry("amount", 50.0).containsEntry("balanceAfter", 50.0)
				.containsEntry("description", "Participación en clase").containsEntry("voided", false));
		assertThat(asientos(curso)).isEqualTo(2);
		problema(ajuste(curso.docente(), curso.cohorte().id(), grantId, "CREDIT", 51, "CLASS_PARTICIPATION", null,
				alumnos), 409, "conflict");
		assertThat(asientos(curso)).isEqualTo(2);
		// Los conceptos, con el texto y para qué operación vale cada uno.
		assertThat(list(get(curso.docente(), BASE + "/coin-grants/concepts", curso.cohorte().id()).expectStatus().isOk()))
				.hasSize(16).contains(Map.of("concept", "OTHER", "label", "Otro motivo", "operations",
						List.of("CREDIT", "DEBIT")));
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 13: cada tope, de un lado y del otro. */
	@Test
	void cada_dato_del_ajuste_tiene_su_tope() {
		Curso curso = curso();
		RestTestClient docente = curso.docente();
		UUID cohorte = curso.cohorte().id();
		List<UUID> uno = List.of(curso.alumno());

		problema(ajuste(docente, cohorte, "DEBIT", 10, "CLASS_PARTICIPATION", null, uno), 400, "validation-error");
		problema(ajuste(docente, cohorte, "CREDIT", 10, "CLASS_PARTICIPATION", "un motivo", uno), 400, "validation-error");
		problema(ajuste(docente, cohorte, "CREDIT", 10, "OTHER", null, uno), 400, "validation-error");
		problema(ajuste(docente, cohorte, "CREDIT", 10, "OTHER", "   ", uno), 400, "validation-error");
		problema(ajuste(docente, cohorte, "CREDIT", 10, "OTHER", "m".repeat(101), uno), 400, "validation-error");
		problema(ajuste(docente, cohorte, "CREDIT", 0, "CLASS_PARTICIPATION", null, uno), 400, "validation-error");
		problema(ajuste(docente, cohorte, "CREDIT", "1000000.01", "CLASS_PARTICIPATION", null, uno), 400,
				"validation-error");
		problema(ajuste(docente, cohorte, "CREDIT", "1.005", "CLASS_PARTICIPATION", null, uno), 400, "validation-error");
		problema(ajuste(docente, cohorte, "CREDIT", 10, "CLASS_PARTICIPATION", null, List.of()), 400, "validation-error");
		problema(ajuste(docente, cohorte, "CREDIT", 10, "CLASS_PARTICIPATION", null, conRelleno(curso.alumno(), 201)), 400,
				"validation-error");
		problema(ajuste(docente, cohorte, "CREDIT", 10, "CLASS_PARTICIPATION", null,
				List.of(curso.alumno(), curso.alumno())), 400, "validation-error");
		assertThat(asientos(curso)).isZero();

		Map<String, Object> motivo = body(ajuste(docente, cohorte, "CREDIT", 10, "OTHER", " " + "m".repeat(100) + " ",
				uno).expectStatus().isCreated());
		assertThat(aplicados(motivo)).hasSize(1);
		Map<String, Object> monto = body(ajuste(docente, cohorte, "CREDIT", "1000000.00", "CLASS_PARTICIPATION", null,
				uno).expectStatus().isCreated());
		assertThat(aplicados(monto)).singleElement().satisfies(a -> assertThat(a).containsEntry("balanceAfter", 1000010.0));
		Map<String, Object> doscientos = body(ajuste(docente, cohorte, "CREDIT", "0.01", "CLASS_PARTICIPATION", null,
				conRelleno(curso.alumno(), 200)).expectStatus().isCreated());
		assertThat(aplicados(doscientos)).hasSize(1);
		assertThat((List<?>) doscientos.get("skipped")).hasSize(199);
		assertThat(jdbc.queryForObject("SELECT description FROM economy_coin_entry WHERE id = ?", String.class,
				UUID.fromString((String) aplicados(motivo).getFirst().get("entryId")))).isEqualTo("m".repeat(100));
		EconomyInvariants.assertHold(jdbc, cohorte);
	}

	/** Criterio 14. */
	@Test
	void se_saltea_a_quien_no_puede_recibirlo_y_se_aplica_al_resto() {
		Curso curso = curso();
		UUID docenteId = curso.escuela().user(Role.PROFESSOR).id();
		UUID sinCuenta = economia.cuenta(curso.escuela(), Role.STUDENT, "SinCuenta").id();
		ajuste(curso.docente(), curso.cohorte().id(), "CREDIT", 100, "CLASS_PARTICIPATION", null, List.of(curso.alumno()))
				.expectStatus().isCreated();

		Map<String, Object> quita = body(ajuste(curso.docente(), curso.cohorte().id(), "DEBIT", 60, "LATE_SUBMISSION",
				null, List.of(docenteId, sinCuenta, curso.otro().id(), curso.alumno())).expectStatus().isCreated());

		assertThat(quita.get("skipped")).isEqualTo(List.of(
				Map.of("studentId", docenteId.toString(), "reason", "SELF_GRANT"),
				Map.of("studentId", sinCuenta.toString(), "reason", "ACCOUNT_NOT_FOUND"),
				Map.of("studentId", curso.otro().id().toString(), "reason", "INSUFFICIENT_FUNDS")));
		assertThat(aplicados(quita)).singleElement().satisfies(a -> assertThat(a)
				.containsEntry("studentId", curso.alumno().toString()).containsEntry("balanceAfter", 40.0));
		problema(ajuste(curso.docente(), curso.cohorte().id(), "DEBIT", 60, "LATE_SUBMISSION", null,
				List.of(docenteId, curso.otro().id())), 409, "conflict");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 15. */
	@Test
	void ajusta_solo_el_docente_con_escritura_en_la_cohorte_o_el_administrador() {
		Curso curso = curso();
		Economia.Cuenta lector = economia.cuenta(curso.escuela(), Role.PROFESSOR, "Lector");
		Economia.asignar(curso.docente(), curso.cohorte(), lector.id(), "PROFESSOR_READ_ONLY");
		List<UUID> uno = List.of(curso.alumno());

		for (RestTestClient sinPermiso : List.of(lector.client(),
				economia.cuenta(curso.escuela(), Role.PROFESSOR, "Ajeno").client(), curso.escuela().as(Role.GESTOR),
				curso.escuela().as(Role.STUDENT))) {
			problema(ajuste(sinPermiso, curso.cohorte().id(), "CREDIT", 5, "CLASS_PARTICIPATION", null, uno), 403,
					"forbidden");
		}
		assertThat(asientos(curso)).isZero();
		ajuste(curso.escuela().as(Role.ADMIN), curso.cohorte().id(), "CREDIT", 5, "CLASS_PARTICIPATION", null, uno)
				.expectStatus().isCreated();
		assertThat(asientos(curso)).isEqualTo(1);
	}

	/** Criterio 16. */
	@Test
	void anular_un_ajuste_no_toma_lo_gastado_y_se_hace_una_vez() {
		Curso curso = curso();
		UUID gastado = entrada(ajuste(curso.docente(), curso.cohorte().id(), "CREDIT", 50, "CLASS_PARTICIPATION", null,
				List.of(curso.alumno())).expectStatus().isCreated());
		en(curso.escuela().id(), transaction,
				() -> ledger.charge(cobro(curso.cohorte().id(), curso.alumno(), "30", UUID.randomUUID())));

		problema(anular(curso.docente(), curso.cohorte().id(), gastado, UUID.randomUUID()), 409, "insufficient-funds");
		assertThat(saldo(curso, curso.alumno())).isEqualTo("20.00");

		UUID credito = entrada(ajuste(curso.docente(), curso.cohorte().id(), "CREDIT", 50, "CLASS_PARTICIPATION", null,
				List.of(curso.alumno())).expectStatus().isCreated());
		Economia.Cuenta colega = economia.cuenta(curso.escuela(), Role.PROFESSOR, "Colega");
		Economia.asignar(curso.docente(), curso.cohorte(), colega.id(), "PROFESSOR");
		problema(anular(colega.client(), curso.cohorte().id(), credito, UUID.randomUUID()), 403, "forbidden");

		UUID voidId = UUID.randomUUID();
		Map<String, Object> anulacion = body(anular(curso.docente(), curso.cohorte().id(), credito, voidId)
				.expectStatus().isCreated());
		assertThat(anulacion).containsEntry("type", "REVERSAL").containsEntry("amount", -50.0)
				.containsEntry("reversalOf", credito.toString()).containsEntry("balanceAfter", 20.0)
				.containsEntry("description", "Anulación de un ajuste manual");
		assertThat(body(anular(curso.docente(), curso.cohorte().id(), credito, voidId).expectStatus().isOk()))
				.containsEntry("id", anulacion.get("id"));
		problema(anular(curso.docente(), curso.cohorte().id(), credito, UUID.randomUUID()), 409, "conflict");
		problema(anular(curso.docente(), curso.cohorte().id(), UUID.fromString((String) anulacion.get("id")),
				UUID.randomUUID()), 404, "not-found");
		assertThat(items(get(curso.escuela().as(Role.STUDENT), BASE + "/accounts/me/coin-movements",
				curso.cohorte().id())).stream().filter(m -> m.get("id").equals(credito.toString())))
				.singleElement().satisfies(m -> assertThat(m).containsEntry("voided", true));

		UUID delColega = entrada(ajuste(colega.client(), curso.cohorte().id(), "CREDIT", 40, "CLASS_PARTICIPATION", null,
				List.of(curso.alumno())).expectStatus().isCreated());
		anular(curso.escuela().as(Role.ADMIN), curso.cohorte().id(), delColega, UUID.randomUUID()).expectStatus()
				.isCreated();
		assertThat(saldo(curso, curso.alumno())).isEqualTo("20.00");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Una cohorte con dos alumnos validados: el de la organización y otro. */
	private Curso curso() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		Economia.validado(docente, escuela.as(Role.STUDENT), cohorte, "1");
		Economia.Cuenta otro = economia.cuenta(escuela, Role.STUDENT, "Otro");
		Economia.validado(docente, otro.client(), cohorte, "2");
		return new Curso(escuela, docente, cohorte, escuela.user(Role.STUDENT).id(), otro);
	}

	private record Curso(TestOrganization escuela, RestTestClient docente, Economia.Cohorte cohorte, UUID alumno,
			Economia.Cuenta otro) {
	}

	/** El alumno de la organización y tantos ids sin cuenta como falten. */
	private static List<UUID> conRelleno(UUID alumno, int total) {
		List<UUID> ids = new ArrayList<>(List.of(alumno));
		while (ids.size() < total) {
			ids.add(UUID.randomUUID());
		}
		return ids;
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> aplicados(Map<String, Object> ajuste) {
		return (List<Map<String, Object>>) ajuste.get("applied");
	}

	private static UUID entrada(RestTestClient.ResponseSpec ajuste) {
		return UUID.fromString((String) aplicados(body(ajuste)).getFirst().get("entryId"));
	}

	private String saldo(Curso curso, UUID alumno) {
		return jdbc.queryForObject("SELECT balance::text FROM economy_account WHERE cohort_id = ? AND student_id = ?",
				String.class, curso.cohorte().id(), alumno);
	}

	private int asientos(Curso curso) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM economy_coin_entry e JOIN economy_account a ON a.id = e.account_id"
				+ " WHERE a.cohort_id = ?", Integer.class, curso.cohorte().id());
	}
}
