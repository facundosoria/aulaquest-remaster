package com.aulaquest.economy;

import java.util.List;
import java.util.UUID;

import com.aulaquest.economy.spi.ChallengeSettlement;
import com.aulaquest.economy.spi.ChallengeStakes;
import com.aulaquest.economy.spi.EconomyAccounts;
import com.aulaquest.economy.spi.EconomyLedger;
import com.aulaquest.economy.spi.LifeStake;
import com.aulaquest.economy.spi.LivesPurchase;
import com.aulaquest.economy.spi.SettlementReceipt;
import com.aulaquest.economy.spi.StakeReceipt;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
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

import static com.aulaquest.economy.Economia.BASE;
import static com.aulaquest.economy.Economia.ajuste;
import static com.aulaquest.economy.Economia.anular;
import static com.aulaquest.economy.Economia.en;
import static com.aulaquest.economy.Economia.get;
import static com.aulaquest.economy.Economia.problema;
import static com.aulaquest.economy.EconomiaSpiIT.cobro;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Criterio 20: lo de una organización no existe para otra, ni por la API ni por el {@code spi}. */
@IntegrationTest
class AislamientoEconomiaIT {

	private final TestOrganizations organizations;
	private final EconomyLedger ledger;
	private final EconomyAccounts accounts;
	private final ChallengeStakes stakes;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	AislamientoEconomiaIT(TestOrganizations organizations, EconomyLedger ledger, EconomyAccounts accounts,
			ChallengeStakes stakes, JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.ledger = ledger;
		this.accounts = accounts;
		this.stakes = stakes;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Test
	void la_cohorte_de_otra_organizacion_no_existe_por_la_api() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID alumno = escuela.user(Role.STUDENT).id();
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		Economia.validado(docente, escuela.as(Role.STUDENT), cohorte, "1");
		UUID entrada = UUID.fromString(Economia.items(get(escuela.as(Role.ADMIN), BASE
				+ "/accounts/{studentId}/life-movements", cohorte.id(), alumno)).getFirst().get("id").toString());
		UUID credito = UUID.fromString((String) ((java.util.Map<?, ?>) ((List<?>) Economia.body(ajuste(docente,
				cohorte.id(), "CREDIT", 10, "CLASS_PARTICIPATION", null, List.of(alumno)).expectStatus().isCreated())
				.get("applied")).getFirst()).get("entryId"));

		TestOrganization otra = organizations.create();
		RestTestClient admin = otra.as(Role.ADMIN);
		RestTestClient suAlumno = otra.as(Role.STUDENT);
		for (String ruta : List.of("/accounts", "/accounts/" + alumno, "/accounts/" + alumno + "/coin-movements",
				"/accounts/" + alumno + "/life-movements", "/accounts/" + alumno + "/items", "/coin-grants/concepts")) {
			problema(get(admin, BASE + ruta, cohorte.id()), 404, "not-found");
		}
		for (String ruta : List.of("/accounts/me", "/accounts/me/coin-movements", "/accounts/me/life-movements",
				"/accounts/me/items")) {
			problema(get(suAlumno, BASE + ruta, cohorte.id()), 404, "not-found");
		}
		problema(ajuste(admin, cohorte.id(), "CREDIT", 10, "CLASS_PARTICIPATION", null, List.of(alumno)), 404,
				"not-found");
		problema(anular(admin, cohorte.id(), credito, UUID.randomUUID()), 404, "not-found");

		assertThat(entrada).isNotNull();
		assertThat(jdbc.queryForObject("SELECT balance::text FROM economy_account WHERE cohort_id = ?", String.class,
				cohorte.id())).isEqualTo("10.00");
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM economy_account WHERE cohort_id = ?", Integer.class,
				cohorte.id())).isEqualTo(1);
	}

	@Test
	void desde_otra_organizacion_el_spi_no_encuentra_la_cuenta() {
		TestOrganization escuela = organizations.create();
		TestOrganization otra = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID alumnoId = escuela.user(Role.STUDENT).id();
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		Economia.validado(docente, escuela.as(Role.STUDENT), cohorte, "1");

		assertThat(TenantScope.call(escuela.id(), () -> accounts.find(cohorte.id(), alumnoId))).isPresent();
		assertThat(TenantScope.call(otra.id(), () -> accounts.find(cohorte.id(), alumnoId))).isEmpty();
		assertThatThrownBy(() -> en(otra.id(), transaction,
				() -> ledger.charge(cobro(cohorte.id(), alumnoId, "1", UUID.randomUUID()))))
				.isInstanceOfSatisfying(ProblemException.class, e -> assertThat(e.type()).isEqualTo(ProblemType.NOT_FOUND));
		assertThatThrownBy(() -> en(otra.id(), transaction, () -> ledger.creditPurchasedLives(
				new LivesPurchase(cohorte.id(), alumnoId, 1, UUID.randomUUID()))))
				.isInstanceOfSatisfying(ProblemException.class, e -> assertThat(e.type()).isEqualTo(ProblemType.NOT_FOUND));
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM economy_account WHERE student_id = ?", Integer.class,
				alumnoId)).isEqualTo(1);
	}

	/**
	 * Los ids que pone quien llama (el del ajuste, el del intento) son únicos dentro de su organización: la
	 * organización B usa el que ya usó A y le va igual que con uno nuevo. Nadie sabe si un id existe en otra.
	 */
	@Test
	void un_id_que_ya_uso_otra_organizacion_vale_como_nuevo() {
		TestOrganization a = organizations.create();
		TestOrganization b = organizations.create();
		UUID grantId = UUID.randomUUID();
		UUID intento = UUID.randomUUID();
		for (TestOrganization escuela : List.of(a, b)) {
			Economia.vidas(escuela, 2, 10);
			RestTestClient docente = escuela.as(Role.PROFESSOR);
			UUID alumno = escuela.user(Role.STUDENT).id();
			Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
			Economia.validado(docente, escuela.as(Role.STUDENT), cohorte, "1");

			ajuste(docente, cohorte.id(), grantId, "CREDIT", 5, "CLASS_PARTICIPATION", null, List.of(alumno))
					.expectStatus().isCreated();
			StakeReceipt reserva = en(escuela.id(), transaction,
					() -> stakes.stakeLife(new LifeStake(cohorte.id(), alumno, intento)));
			assertThat(reserva.repeated()).isFalse();
			SettlementReceipt liquidado = en(escuela.id(), transaction, () -> stakes.settle(
					new ChallengeSettlement(cohorte.id(), alumno, intento, false, null, null)));
			assertThat(liquidado.repeated()).isFalse();
			assertThat(liquidado.lifeLost()).isTrue();
			assertThat(jdbc.queryForObject("SELECT balance::text FROM economy_account WHERE cohort_id = ?", String.class,
					cohorte.id())).isEqualTo("5.00");
			EconomyInvariants.assertHold(jdbc, cohorte.id());
		}
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM economy_coin_grant WHERE id = ?", Integer.class, grantId))
				.isEqualTo(2);
	}
}
