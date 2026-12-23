package com.aulaquest.economy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.courses.spi.event.StudentUnenrolled;
import com.aulaquest.economy.spi.ChallengeStakes;
import com.aulaquest.economy.spi.ChallengeSettlement;
import com.aulaquest.economy.spi.LifeStake;
import com.aulaquest.economy.spi.SettlementReceipt;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.economy.Economia.ajuste;
import static com.aulaquest.economy.Economia.body;
import static com.aulaquest.economy.Economia.cuentaPropia;
import static com.aulaquest.economy.Economia.en;
import static com.aulaquest.economy.Economia.saldo;
import static org.assertj.core.api.Assertions.assertThat;

/** La cuenta de quien reinscriben (criterios 26 y 27 de {@code courses}). */
@IntegrationTest
class ReinscripcionCuentaIT {

	private final TestOrganizations organizations;
	private final ChallengeStakes stakes;
	private final ApplicationEventPublisher events;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	ReinscripcionCuentaIT(TestOrganizations organizations, AccountService accounts, ChallengeStakes stakes,
			ApplicationEventPublisher events, JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.stakes = stakes;
		this.events = events;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** Criterio 26: la misma cuenta, sin asientos nuevos, y la vida que estaba en juego no vuelve a jugarse. */
	@Test
	void vuelve_con_lo_que_tenia_sin_premios_ni_vidas_de_mas() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		RestTestClient alumno = escuela.as(Role.STUDENT);
		UUID alumnoId = escuela.user(Role.STUDENT).id();
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		UUID inscripcion = Economia.validado(docente, alumno, cohorte, "1");
		ajuste(docente, cohorte.id(), "CREDIT", 80, "CLASS_PARTICIPATION", null, List.of(alumnoId))
				.expectStatus().isCreated();
		UUID intento = UUID.randomUUID();
		en(escuela.id(), transaction, () -> stakes.stakeLife(new LifeStake(cohorte.id(), alumnoId, intento)));
		long asientos = asientos(cohorte);

		Economia.retirar(docente, inscripcion);
		Economia.post(docente, Economia.COURSES + "/enrollments/{id}/reactivate", Map.of(), inscripcion)
				.expectStatus().isOk();

		Map<String, Object> vuelta = body(cuentaPropia(alumno, cohorte.id()).expectStatus().isOk());
		assertThat(vuelta).containsEntry("status", "OPEN").containsEntry("lives", 3)
				.containsEntry("reservedLives", 0);
		assertThat(saldo(vuelta)).isEqualByComparingTo("80");
		assertThat(asientos(cohorte)).isEqualTo(asientos);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM economy_account WHERE cohort_id = ?", Long.class,
				cohorte.id())).isEqualTo(1);
		// Pendiente del dueño: el retiro liberó la reserva, así que desaprobar ese intento ya no cuesta la vida.
		SettlementReceipt liquidado = en(escuela.id(), transaction, () -> stakes
				.settle(new ChallengeSettlement(cohorte.id(), alumnoId, intento, false, BigDecimal.ZERO, "intento")));
		assertThat(liquidado.lifeLost()).isFalse();
		assertThat(liquidado.livesAfter()).isEqualTo(3);
		EconomyInvariants.assertHold(jdbc, cohorte.id());
	}

	/** Criterio 27: el aviso del retiro que llega después del de la reinscripción no cierra la cuenta. */
	@Test
	void un_aviso_de_retiro_atrasado_no_cierra_la_cuenta_de_quien_cursa() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID alumnoId = escuela.user(Role.STUDENT).id();
		Economia.Cohorte cohorte = Economia.cohorteActiva(docente);
		UUID inscripcion = Economia.validado(docente, escuela.as(Role.STUDENT), cohorte, "1");
		UUID intento = UUID.randomUUID();
		en(escuela.id(), transaction, () -> stakes.stakeLife(new LifeStake(cohorte.id(), alumnoId, intento)));

		TenantScope.run(escuela.id(), () -> transaction.executeWithoutResult(tx -> events.publishEvent(
				new StudentUnenrolled(escuela.id(), cohorte.id(), alumnoId, inscripcion, Instant.now()))));

		assertThat(jdbc.queryForObject("SELECT status || ' ' || reserved_lives FROM economy_account WHERE cohort_id = ?",
				String.class, cohorte.id())).isEqualTo("OPEN 1");
	}

	private long asientos(Economia.Cohorte cohorte) {
		return jdbc.queryForObject("""
				SELECT (SELECT COUNT(*) FROM economy_coin_entry e JOIN economy_account a ON a.id = e.account_id
				        WHERE a.cohort_id = ?)
				     + (SELECT COUNT(*) FROM economy_life_entry e JOIN economy_account a ON a.id = e.account_id
				        WHERE a.cohort_id = ?)""", Long.class, cohorte.id(), cohorte.id());
	}
}
