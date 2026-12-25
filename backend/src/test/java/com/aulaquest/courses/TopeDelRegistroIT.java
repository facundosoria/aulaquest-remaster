package com.aulaquest.courses;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.courses.application.RosterSender;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/** Los lugares del tope para el registro (courses-padron-e-invitaciones T9). Las filas se arman en la base. */
@IntegrationTest
class TopeDelRegistroIT {

	private final TestOrganizations organizations;
	private final Cursos cursos;
	private final RosterSender sender;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	TopeDelRegistroIT(TestOrganizations organizations, AccountService accounts, OrganizationSettings settings,
			RestTestClient http, RosterSender sender, JdbcTemplate jdbc, TransactionTemplate transaction) {
		this.organizations = organizations;
		this.cursos = new Cursos(accounts, settings, http);
		this.sender = sender;
		this.jdbc = jdbc;
		this.transaction = transaction;
	}

	/** La cola y el tope son de toda la instalación. */
	@BeforeEach
	void sin_nada_pendiente() {
		jdbc.update("update courses_roster_entry set status = 'NOT_INVITED' where status = 'QUEUED'");
		jdbc.update("update courses_invitation_slot set used_at = null");
	}

	@Test
	void con_una_tanda_grande_del_docente_un_pedido_de_registro_sale_en_el_minuto_siguiente() {
		UUID lista = cohorte();
		UUID registro = cohorte();
		delPersonal(lista, 60);
		assertThat(sender.sendBatch()).isEqualTo(20);
		// Llega después que las 40 del docente que siguen en cola.
		delRegistro(registro, 1);

		pasaUnMinuto();
		assertThat(sender.sendBatch()).isEqualTo(20);

		assertThat(invitadas(registro)).isOne();
		assertThat(invitadas(lista)).isEqualTo(39);
	}

	@Test
	void muchos_pedidos_de_registro_no_toman_mas_de_cinco_lugares_si_el_docente_espera() {
		UUID registro = cohorte();
		UUID lista = cohorte();
		delRegistro(registro, 30);
		delPersonal(lista, 40);

		assertThat(sender.sendBatch()).isEqualTo(20);
		assertThat(invitadas(registro)).isEqualTo(5);
		assertThat(invitadas(lista)).isEqualTo(15);
		assertThat(sender.sendBatch()).isZero();

		pasaUnMinuto();
		assertThat(sender.sendBatch()).isEqualTo(20);
		assertThat(invitadas(registro)).isEqualTo(10);
		assertThat(invitadas(lista)).isEqualTo(30);
	}

	@Test
	void lo_que_el_registro_no_usa_queda_para_el_docente_en_la_misma_vuelta_y_al_reves() {
		UUID registro = cohorte();
		UUID lista = cohorte();
		delRegistro(registro, 2);
		delPersonal(lista, 30);

		assertThat(sender.sendBatch()).isEqualTo(20);
		assertThat(invitadas(registro)).isEqualTo(2);
		assertThat(invitadas(lista)).isEqualTo(18);

		jdbc.update("update courses_roster_entry set status = 'NOT_INVITED' where status = 'QUEUED'");
		delRegistro(registro, 30);
		pasaUnMinuto();
		assertThat(sender.sendBatch()).isEqualTo(20);
		assertThat(invitadas(registro)).isEqualTo(22);
	}

	@Test
	void el_docente_ocupa_los_lugares_del_registro_al_final() {
		UUID lista = cohorte();
		UUID registro = cohorte();
		delPersonal(lista, 15);
		assertThat(sender.sendBatch()).isEqualTo(15);

		delPersonal(lista, 10);
		delRegistro(registro, 1);
		// Sin esperar el minuto: los cinco del registro siguen libres. El que no usa queda para el docente.
		assertThat(sender.sendBatch()).isEqualTo(5);

		assertThat(invitadas(registro)).isOne();
		assertThat(invitadas(lista)).isEqualTo(19);
	}

	/** La otra instancia tiene tres de los cinco lugares tomados en su transacción: el registro no pasa a los demás. */
	@Test
	void con_lugares_del_registro_tomados_por_otra_transaccion_no_pasa_a_los_del_docente() throws Exception {
		UUID registro = cohorte();
		UUID lista = cohorte();
		delRegistro(registro, 30);
		delPersonal(lista, 30);
		CountDownLatch taken = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		ExecutorService threads = Executors.newFixedThreadPool(2);
		try {
			Future<?> other = threads.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList("select slot from courses_invitation_slot where slot <= 3 for update");
				taken.countDown();
				esperar(release);
			}));
			assertThat(taken.await(10, TimeUnit.SECONDS)).isTrue();
			assertThat(threads.submit(sender::sendBatch).get(30, TimeUnit.SECONDS)).isEqualTo(17);
			release.countDown();
			other.get(20, TimeUnit.SECONDS);
		} finally {
			release.countDown();
			threads.shutdownNow();
		}
		assertThat(invitadas(registro)).isEqualTo(2);
		assertThat(invitadas(lista)).isEqualTo(15);
	}

	@Test
	void dos_instancias_a_la_vez_no_pasan_de_cinco_de_registro_ni_de_veinte() throws Exception {
		UUID registro = cohorte();
		UUID lista = cohorte();
		delRegistro(registro, 30);
		delPersonal(lista, 30);
		ExecutorService threads = Executors.newFixedThreadPool(2);
		try {
			Future<Integer> one = threads.submit(sender::sendBatch);
			Future<Integer> two = threads.submit(sender::sendBatch);
			int sent = one.get(60, TimeUnit.SECONDS) + two.get(60, TimeUnit.SECONDS);

			assertThat(sent).isPositive().isLessThanOrEqualTo(20)
					.isEqualTo(invitadas(registro) + invitadas(lista));
		} finally {
			threads.shutdownNow();
		}
		assertThat(invitadas(registro)).isBetween(1, 5);
	}

	private UUID cohorte() {
		TestOrganization escuela = organizations.create();
		return cursos.cohorteActiva(escuela, escuela.as(Role.PROFESSOR)).id();
	}

	private void delPersonal(UUID cohort, int cuantas) {
		encoladas(cohort, cuantas, false);
	}

	private void delRegistro(UUID cohort, int cuantas) {
		encoladas(cohort, cuantas, true);
	}

	private void encoladas(UUID cohort, int cuantas, boolean selfRequested) {
		jdbc.update("""
				insert into courses_roster_entry (id, version, organization_id, cohort_id, email, first_names,
				    last_names, status, queued_at, self_requested, created_by, created_at)
				select gen_random_uuid(), 0, organization_id, id, 'tope-' || gen_random_uuid() || '@example.com',
				    'Ana', 'Paz', 'QUEUED', clock_timestamp(), ?, created_by, now()
				from courses_cohort, generate_series(1, ?) n where id = ?""", selfRequested, cuantas, cohort);
	}

	private int invitadas(UUID cohort) {
		return jdbc.queryForObject("select count(*) from courses_roster_entry where cohort_id = ? "
				+ "and status = 'INVITED'", Integer.class, cohort);
	}

	/** Como si hubiera pasado el minuto del tope. */
	private void pasaUnMinuto() {
		jdbc.update("update courses_invitation_slot set used_at = used_at - interval '61 seconds'");
	}

	private static void esperar(CountDownLatch latch) {
		try {
			latch.await(30, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			throw new IllegalStateException(e);
		}
	}
}
