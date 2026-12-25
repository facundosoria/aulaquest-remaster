package com.aulaquest.courses;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.courses.application.EnrollmentService;
import com.aulaquest.courses.application.RosterSender;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.application.InvitationService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.SentMails;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.courses.Cursos.body;
import static com.aulaquest.courses.Cursos.get;
import static com.aulaquest.courses.Cursos.id;
import static com.aulaquest.courses.Cursos.items;
import static com.aulaquest.courses.Cursos.materia;
import static com.aulaquest.courses.Cursos.post;
import static org.assertj.core.api.Assertions.assertThat;

/** Mandar las invitaciones de la lista de a poco. Criterios 8 a 11, 20 y 21. Los correos son de prueba. */
@IntegrationTest
class InvitarPadronIT {

	private static final String INVITATIONS = "/cohorts/{id}/roster/invitations";

	private final TestOrganizations organizations;
	private final Cursos cursos;
	private final RosterSender sender;
	private final SentMails mails;
	private final InvitationService invitations;
	private final EnrollmentService enrollments;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	InvitarPadronIT(TestOrganizations organizations, AccountService accounts, OrganizationSettings settings,
			RestTestClient http, RosterSender sender, SentMails mails, InvitationService invitations,
			EnrollmentService enrollments, JdbcTemplate jdbc, TransactionTemplate transaction) {
		this.organizations = organizations;
		this.cursos = new Cursos(accounts, settings, http);
		this.sender = sender;
		this.mails = mails;
		this.invitations = invitations;
		this.enrollments = enrollments;
		this.jdbc = jdbc;
		this.transaction = transaction;
	}

	/** La cola y el tope son de toda la instalación: cada test arranca sin filas en cola y con el minuto libre. */
	@BeforeEach
	void sin_nada_pendiente() {
		jdbc.update("update courses_roster_entry set status = 'NOT_INVITED' where status = 'QUEUED'");
		jdbc.update("update courses_invitation_slot set used_at = null");
	}

	@Test
	void el_boton_encola_a_los_no_invitados_una_sola_vez_y_no_en_borrador() {
		Aula aula = aula();
		enLista(aula, correo("uno"));
		UUID second = enLista(aula, correo("dos"));

		assertThat(encolar(aula)).isEqualTo(2);
		assertThat(encolar(aula)).isZero();
		assertThat(encolar(aula, List.of(second))).isZero();
		assertThat(estados(aula)).containsExactly("QUEUED", "QUEUED");

		UUID draft = cursos.cohorte(aula.escuela(), aula.docente(), materia(aula.docente(), "Borrador " + second));
		enLista(new Aula(aula.escuela(), aula.docente(), draft), correo("borrador"));
		post(aula.docente(), INVITATIONS, Map.of(), draft).expectStatus().isEqualTo(409);
		assertThat(estados(draft)).containsExactly("NOT_INVITED");
	}

	@Test
	void encola_quien_puede_cargar_la_lista_y_solo_filas_de_esa_cohorte() {
		Aula aula = aula();
		UUID entry = enLista(aula, correo("permiso"));
		Cursos.Cuenta reader = cursos.cuenta(aula.escuela(), Role.PROFESSOR, "Lectora");
		post(aula.docente(), "/cohorts/{id}/professors",
				Map.of("accountId", reader.id(), "role", "PROFESSOR_READ_ONLY"), aula.cohort())
				.expectStatus().isCreated();
		Aula other = aula();

		post(reader.client(), INVITATIONS, Map.of(), aula.cohort()).expectStatus().isForbidden();
		post(aula.escuela().as(Role.STUDENT), INVITATIONS, Map.of(), aula.cohort()).expectStatus().isForbidden();
		post(other.escuela().as(Role.ADMIN), INVITATIONS, Map.of(), aula.cohort()).expectStatus().isNotFound();
		post(other.docente(), INVITATIONS, Map.of("entryIds", List.of(entry)), other.cohort()).expectStatus()
				.isNotFound();
		post(aula.docente(), INVITATIONS, Map.of("entryIds", java.util.Collections.nCopies(351, entry)),
				aula.cohort()).expectStatus().isBadRequest();
		assertThat(encolar(aula, List.of())).isZero();
		assertThat(estados(aula)).containsExactly("NOT_INVITED");
		// Sin cuerpo es como sin lista: todos los no invitados.
		assertThat(body(aula.docente().post().uri(Cursos.BASE + INVITATIONS, aula.cohort()).exchange()
				.expectStatus().isEqualTo(202))).containsEntry("queued", 1);
	}

	@Test
	void salen_veinte_por_minuto_sumando_organizaciones() {
		Aula first = aula();
		Aula second = aula();
		llenar(first, 15);
		llenar(second, 10);
		encolar(first);
		encolar(second);

		assertThat(sender.sendBatch()).isEqualTo(20);
		assertThat(sender.sendBatch()).isZero();
		assertThat(contar(first, "INVITED") + contar(second, "INVITED")).isEqualTo(20);
		// Las más viejas salen primero.
		assertThat(contar(first, "INVITED")).isEqualTo(15);

		pasaUnMinuto();
		assertThat(sender.sendBatch()).isEqualTo(5);
		assertThat(contar(second, "INVITED")).isEqualTo(10);
		assertThat(mandadosA(first, second)).hasSize(25).containsOnly(1);
	}

	@Test
	void lo_que_otra_instancia_tiene_tomado_del_tope_no_se_vuelve_a_usar() throws Exception {
		Aula aula = aula();
		llenar(aula, 20);
		encolar(aula);
		CountDownLatch taken = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		ExecutorService threads = Executors.newFixedThreadPool(2);
		try {
			Future<?> other = threads.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList("select slot from courses_invitation_slot where slot <= 15 for update");
				taken.countDown();
				esperar(release);
			}));
			assertThat(taken.await(10, TimeUnit.SECONDS)).isTrue();
			assertThat(threads.submit(sender::sendBatch).get(30, TimeUnit.SECONDS)).isEqualTo(5);
			release.countDown();
			other.get(20, TimeUnit.SECONDS);
		} finally {
			release.countDown();
			threads.shutdownNow();
		}
	}

	@Test
	void dos_instancias_a_la_vez_no_pasan_el_tope_ni_repiten_una_fila() throws Exception {
		Aula aula = aula();
		llenar(aula, 40);
		encolar(aula);
		ExecutorService threads = Executors.newFixedThreadPool(2);
		try {
			Future<Integer> one = threads.submit(sender::sendBatch);
			Future<Integer> two = threads.submit(sender::sendBatch);
			int sent = one.get(60, TimeUnit.SECONDS) + two.get(60, TimeUnit.SECONDS);

			assertThat(sent).isPositive().isLessThanOrEqualTo(20).isEqualTo(contar(aula, "INVITED"));
		} finally {
			threads.shutdownNow();
		}
		for (int round = 0; round < 3; round++) {
			pasaUnMinuto();
			sender.sendBatch();
		}
		assertThat(contar(aula, "INVITED")).isEqualTo(40);
		assertThat(mandadosA(aula)).hasSize(40).containsOnly(1);
	}

	@Test
	void cada_correo_recibe_lo_que_corresponde_a_su_cuenta() {
		Aula aula = aula();
		String nuevo = correo("nuevo");
		String pendiente = correo("pendiente");
		invitarAMano(aula.escuela(), pendiente);
		String oldLink = mails.lastLinkTo(pendiente);
		String activo = correoDe(cursos.cuenta(aula.escuela(), Role.STUDENT, "Activo"));
		String docente = aula.escuela().user(Role.PROFESSOR).email();
		enLista(aula, nuevo);
		enLista(aula, pendiente);
		enLista(aula, activo);
		enLista(aula, docente);
		int activoAntes = mails.countTo(activo);
		int docenteAntes = mails.countTo(docente);
		encolar(aula);

		assertThat(sender.sendBatch()).isEqualTo(3);

		assertThat(cuentas(aula.escuela(), nuevo)).containsExactly("STUDENT PENDING_EMAIL");
		assertThat(mails.countTo(nuevo)).isEqualTo(1);
		assertThat(mails.lastLinkTo(nuevo)).contains("token=");
		assertThat(mails.lastLinkTo(pendiente)).contains("token=").isNotEqualTo(oldLink);
		assertThat(mails.countTo(activo)).isEqualTo(activoAntes + 1);
		assertThat(mails.lastTo(activo).subject()).isEqualTo("Te esperan en un curso de AulaQuest");
		assertThat(mails.countTo(docente)).isEqualTo(docenteAntes);
		assertThat(estado(aula, nuevo)).isEqualTo("INVITED");
		assertThat(estado(aula, pendiente)).isEqualTo("INVITED");
		assertThat(estado(aula, activo)).isEqualTo("INVITED");
		assertThat(estado(aula, docente)).isEqualTo("CANNOT_INVITE");
		// Nombrada, la que no se pudo invitar vuelve a la cola.
		assertThat(encolar(aula, List.of(fila(aula, docente)))).isEqualTo(1);
	}

	@Test
	void volver_a_invitar_a_la_misma_persona_tiene_tope() {
		Aula aula = aula();
		String pendiente = correo("insistida");
		String activo = correoDe(cursos.cuenta(aula.escuela(), Role.STUDENT, "Insistido"));
		List<UUID> both = List.of(enLista(aula, pendiente), enLista(aula, activo));
		int activoAntes = mails.countTo(activo);

		for (int round = 0; round < 6; round++) {
			encolar(aula, both);
			sender.sendBatch();
			pasaUnMinuto();
		}

		// La primera invitación y tres enlaces nuevos; avisos, tres.
		assertThat(mails.countTo(pendiente)).isEqualTo(4);
		assertThat(mails.countTo(activo)).isEqualTo(activoAntes + 3);
		assertThat(estados(aula)).containsOnly("INVITED");

		pasaLaVentanaDeAvisos();
		encolar(aula, both);
		sender.sendBatch();
		assertThat(mails.countTo(activo)).isEqualTo(activoAntes + 4);
	}

	@Test
	void borrar_y_volver_a_cargar_no_reinicia_los_avisos_y_la_ventana_vencida_se_borra() {
		jdbc.update("delete from courses_invitation_notice");
		Aula aula = aula();
		String activo = correoDe(cursos.cuenta(aula.escuela(), Role.STUDENT, "Recargado"));
		int before = mails.countTo(activo);

		int sent = 0;
		for (int round = 0; round < 8; round++) {
			UUID row = enLista(aula, activo);
			encolar(aula);
			sent += sender.sendBatch();
			if (round >= 3) {
				assertThat(estado(aula, activo)).isEqualTo("NOT_INVITED");
			}
			aula.docente().delete().uri(Cursos.BASE + "/cohorts/{id}/roster/{entry}", aula.cohort(), row).exchange()
					.expectStatus().isNoContent();
			pasaUnMinuto();
		}

		assertThat(sent).isEqualTo(3);
		assertThat(mails.countTo(activo)).isEqualTo(before + 3);
		// Se guarda una huella, no el correo, y se va sola.
		assertThat(jdbc.queryForList("select key_hash from courses_invitation_notice", String.class)).singleElement()
				.satisfies(key -> assertThat(key).hasSize(64).doesNotContain("@"));
		pasaLaVentanaDeAvisos();
		sender.sendBatch();
		assertThat(jdbc.queryForObject("select count(*) from courses_invitation_notice", Integer.class)).isZero();
	}

	@Test
	void los_avisos_de_una_persona_se_cuentan_entre_todas_sus_cohortes() {
		Aula first = aula();
		String activo = correoDe(cursos.cuenta(first.escuela(), Role.STUDENT, "Repetido"));
		int before = mails.countTo(activo);
		List<Aula> aulas = new ArrayList<>(List.of(first));
		for (int i = 0; i < 4; i++) {
			Cursos.Activa otra = cursos.cohorteActiva(first.escuela(), first.docente());
			aulas.add(new Aula(first.escuela(), first.docente(), otra.id(), otra.code()));
		}
		for (Aula aula : aulas) {
			enLista(aula, activo);
			encolar(aula);
		}

		assertThat(sender.sendBatch()).isEqualTo(3);
		assertThat(mails.countTo(activo)).isEqualTo(before + 3);
	}

	@Test
	void los_avisos_se_cuentan_por_organizacion() {
		Aula first = aula();
		Aula other = aula();
		String email = correo("en-dos");
		cuentaActiva(first, email);
		cuentaActiva(other, email);
		List<UUID> row = List.of(enLista(first, email));
		for (int round = 0; round < 3; round++) {
			encolar(first, row);
			assertThat(sender.sendBatch()).isEqualTo(1);
			pasaUnMinuto();
		}

		enLista(other, email);
		encolar(other);

		assertThat(sender.sendBatch()).isEqualTo(1);
		assertThat(estado(other, email)).isEqualTo("INVITED");
	}

	@Test
	void el_contador_de_avisos_no_se_limpia_antes_de_los_15_minutos() {
		Aula aula = aula();
		String email = correo("antes-de-hora");
		cuentaActiva(aula, email);
		List<UUID> row = List.of(enLista(aula, email));
		for (int round = 0; round < 3; round++) {
			encolar(aula, row);
			assertThat(sender.sendBatch()).isEqualTo(1);
			pasaUnMinuto();
		}

		jdbc.update("update courses_invitation_notice set window_started_at = window_started_at - interval '14 minutes'");
		encolar(aula, row);

		assertThat(sender.sendBatch()).isZero();
		assertThat(mails.countTo(email)).isEqualTo(3);
	}

	@Test
	void con_la_inscripcion_cerrada_la_ya_invitada_sigue_invitada_y_al_inscribirse_se_va_el_motivo() {
		Aula aula = aula();
		Cursos.Cuenta student = cursos.cuenta(aula.escuela(), Role.STUDENT, "Cerrada");
		String email = correoDe(student);
		List<UUID> row = List.of(enLista(aula, email));
		encolar(aula);
		sender.sendBatch();
		jdbc.update("update courses_cohort set enrollment_deadline = current_date - 2 where id = ?", aula.cohort());

		encolar(aula, row);
		assertThat(sender.sendBatch()).isZero();

		assertThat(estado(aula, email)).isEqualTo("INVITED");
		assertThat(mostrado(aula, email)).containsEntry("status", "ACTIVATED").containsEntry("notSentReason", "CLOSED");
		assertThat(encolar(aula)).isZero();
		jdbc.update("update courses_cohort set enrollment_deadline = null where id = ?", aula.cohort());
		inscribir(aula, student, "1");
		assertThat(mostrado(aula, email)).containsEntry("status", "ENROLLED").containsEntry("notSentReason", null);
	}

	@Test
	void con_el_tope_gastado_el_docente_ve_el_mismo_motivo_sea_como_sea_la_cuenta() {
		Aula aula = aula();
		String active = correo("tope-activa");
		cuentaActiva(aula, active);
		String pending = correo("tope-pendiente");
		invitarAMano(aula.escuela(), pending);
		UUID account = jdbc.queryForObject("select id from identity_account where organization_id = ? and email = ?",
				UUID.class, aula.escuela().id(), pending);
		for (int i = 0; i < 3; i++) {
			aula.escuela().as(Role.ADMIN).post().uri("/api/v1/accounts/{id}/invitation", account).exchange()
					.expectStatus().isNoContent();
		}
		List<UUID> row = List.of(enLista(aula, active));
		for (int round = 0; round < 3; round++) {
			encolar(aula, row);
			sender.sendBatch();
			pasaUnMinuto();
		}
		encolar(aula, row);
		enLista(aula, pending);
		encolar(aula);

		assertThat(sender.sendBatch()).isZero();

		assertThat(mostrado(aula, active)).containsEntry("notSentReason", "RECENTLY_SENT");
		assertThat(mostrado(aula, pending)).containsEntry("status", "NOT_INVITED")
				.containsEntry("notSentReason", "RECENTLY_SENT");
	}

	/** Una cuenta de alumno ya activada, con ese correo. */
	private void cuentaActiva(Aula aula, String email) {
		UUID account = cursos.cuenta(aula.escuela(), Role.STUDENT, "Activa").id();
		jdbc.update("update identity_account set email = ? where id = ?", email, account);
	}

	@Test
	void una_falla_pasajera_de_la_base_se_reintenta_y_no_descarta_la_fila() {
		for (String state : List.of("40P01", "55P03", "40001")) {
			Aula aula = aula();
			String once = correo("pasajera");
			String always = correo("insistente");
			enLista(aula, once);
			enLista(aula, always);
			encolar(aula);
			jdbc.execute("create sequence prueba_pasajera");
			falla(once, state, "if nextval('prueba_pasajera') > 1 then return new; end if;");
			falla(always, state, "");
			try {
				assertThat(sender.sendBatch()).as(state).isEqualTo(1);
			} finally {
				sinFallas();
				jdbc.execute("drop sequence prueba_pasajera");
			}

			assertThat(estado(aula, once)).as(state).isEqualTo("INVITED");
			assertThat(estado(aula, always)).as(state).isEqualTo("QUEUED");
			assertThat(sender.sendBatch()).as(state).isEqualTo(1);
			assertThat(mails.countTo(always)).as(state).isEqualTo(1);
		}
	}

	@Test
	void una_fila_que_siempre_cae_no_frena_a_las_demas_y_dos_cortan_la_vuelta() {
		Aula aula = aula();
		List<String> broken = List.of(correo("caida-1"), correo("caida-2"), correo("caida-3"));
		broken.subList(0, 1).forEach(email -> enLista(aula, email));
		encolar(aula);
		String good = correo("detras");
		enLista(aula, good);
		encolar(aula);
		broken.forEach(email -> falla(email, "57014", ""));
		try {
			assertThat(sender.sendBatch()).isEqualTo(1);
			assertThat(mails.countTo(good)).isEqualTo(1);

			broken.subList(1, 3).forEach(email -> enLista(aula, email));
			encolar(aula);
			String later = correo("al-final");
			enLista(aula, later);
			encolar(aula);
			pasaUnMinuto();
			// Las dos caídas más viejas cortan la vuelta; quedan al final, y en la siguiente sale la buena.
			assertThat(sender.sendBatch()).isZero();
			assertThat(sender.sendBatch()).isEqualTo(1);
			assertThat(mails.countTo(later)).isEqualTo(1);
		} finally {
			sinFallas();
		}
		assertThat(contar(aula, "QUEUED")).isEqualTo(3);
	}

	@Test
	void con_la_inscripcion_cerrada_o_llena_no_se_invita_y_el_docente_ve_el_motivo() {
		Aula aula = aula();
		String late = correo("tarde");
		enLista(aula, late);
		jdbc.update("update courses_cohort set enrollment_deadline = current_date - 2 where id = ?", aula.cohort());
		encolar(aula);
		Aula full = aula();
		inscribir(full, cursos.cuenta(full.escuela(), Role.STUDENT, "Unico"), "1");
		jdbc.update("update courses_cohort set max_students = 1 where id = ?", full.cohort());
		String extra = correo("sobra");
		enLista(full, extra);
		encolar(full);

		assertThat(sender.sendBatch()).isZero();

		assertThat(mails.countTo(late) + mails.countTo(extra)).isZero();
		assertThat(cuentas(aula.escuela(), late)).isEmpty();
		assertThat(mostrado(aula, late)).containsEntry("status", "NOT_INVITED").containsEntry("notSentReason", "CLOSED");
		assertThat(mostrado(full, extra)).containsEntry("status", "NOT_INVITED").containsEntry("notSentReason", "FULL");
		jdbc.update("update courses_cohort set max_students = 5 where id = ?", full.cohort());
		assertThat(encolar(full)).isEqualTo(1);
		assertThat(sender.sendBatch()).isEqualTo(1);
		assertThat(mostrado(full, extra)).containsEntry("status", "INVITED").containsEntry("notSentReason", null);
	}

	@Test
	void lo_que_no_manda_correo_no_gasta_lugar_ni_figura_como_enviado() {
		Aula aula = aula();
		String teacher = aula.escuela().user(Role.PROFESSOR).email();
		String exhausted = correo("agotada");
		invitarAMano(aula.escuela(), exhausted);
		UUID account = jdbc.queryForObject("select id from identity_account where organization_id = ? and email = ?",
				UUID.class, aula.escuela().id(), exhausted);
		for (int i = 0; i < 3; i++) {
			aula.escuela().as(Role.ADMIN).post().uri("/api/v1/accounts/{id}/invitation", account).exchange()
					.expectStatus().isNoContent();
		}
		enLista(aula, exhausted);
		enLista(aula, teacher);
		int before = mails.countTo(exhausted);
		encolar(aula);

		assertThat(sender.sendBatch()).isZero();

		assertThat(mails.countTo(exhausted)).isEqualTo(before);
		assertThat(estado(aula, exhausted)).isEqualTo("NOT_INVITED");
		assertThat(jdbc.queryForObject("select count(*) from courses_invitation_slot where used_at is not null",
				Integer.class)).isZero();
	}

	@Test
	void borrar_una_fila_espera_a_la_tarea_que_la_esta_enviando() throws Exception {
		Aula aula = aula();
		String email = correo("borrada");
		UUID row = enLista(aula, email);
		encolar(aula);
		ExecutorService threads = Executors.newFixedThreadPool(2);
		try {
			List<Future<Integer>> both = new ArrayList<>();
			transaction.executeWithoutResult(tx -> {
				jdbc.queryForList("select id from identity_organization where id = ? for update",
						aula.escuela().id());
				both.add(threads.submit(sender::sendBatch));
				hasta(() -> frenados("identity_organization") > 0);
				both.add(threads.submit(() -> aula.docente().delete()
						.uri(Cursos.BASE + "/cohorts/{id}/roster/{entry}", aula.cohort(), row).exchange()
						.returnResult(Void.class).getStatus().value()));
				hasta(() -> frenados("") > 1);
			});
			assertThat(both.get(0).get(30, TimeUnit.SECONDS)).isEqualTo(1);
			assertThat(both.get(1).get(30, TimeUnit.SECONDS)).isEqualTo(204);
		} finally {
			threads.shutdownNow();
		}
		assertThat(mails.countTo(email)).isEqualTo(1);
		assertThat(estados(aula)).isEmpty();
	}

	@Test
	void veinte_filas_que_fallan_no_frenan_a_la_buena_ni_vuelven_solas() {
		Aula aula = aula();
		for (int i = 0; i < 20; i++) {
			enLista(aula, "cambio" + i + "@example.org");
		}
		encolar(aula);
		// Encolada después: queda detrás de las veinte.
		String buena = correo("buena");
		enLista(aula, buena);
		encolar(aula);
		aula.escuela().as(Role.ADMIN).put().uri("/api/v1/administration/parameters/PAR-26")
				.contentType(MediaType.APPLICATION_JSON).body(Map.of("value", List.of("example.com")))
				.exchange().expectStatus().isOk();

		assertThat(sender.sendBatch()).isZero();
		assertThat(contar(aula, "CANNOT_INVITE")).isEqualTo(20);
		pasaUnMinuto();
		assertThat(sender.sendBatch()).isEqualTo(1);
		assertThat(mails.countTo(buena)).isEqualTo(1);
		pasaUnMinuto();
		assertThat(sender.sendBatch()).isZero();
		assertThat(contar(aula, "CANNOT_INVITE")).isEqualTo(20);
		assertThat(encolar(aula)).isZero();
	}

	@Test
	void con_la_cuenta_suspendida_o_de_baja_no_se_invita_y_con_una_invitacion_anulada_si() {
		Aula aula = aula();
		TestOrganization escuela = aula.escuela();
		Cursos.Cuenta suspended = cursos.cuenta(escuela, Role.STUDENT, "Suspendido");
		Cursos.Cuenta gone = cursos.cuenta(escuela, Role.STUDENT, "Baja");
		String suspendido = correoDe(suspended);
		String baja = correoDe(gone);
		jdbc.update("update identity_account set status = 'SUSPENDED' where id = ?", suspended.id());
		escuela.as(Role.ADMIN).post().uri("/api/v1/accounts/{id}/deactivation", gone.id())
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("currentPassword", escuela.user(Role.ADMIN).password(), "email", baja))
				.exchange().expectStatus().isNoContent();
		String anulada = correo("anulada");
		invitarAMano(escuela, anulada);
		escuela.as(Role.ADMIN).delete().uri("/api/v1/accounts/{id}/invitation", jdbc.queryForObject(
				"select id from identity_account where organization_id = ? and email = ?", UUID.class,
				escuela.id(), anulada)).exchange().expectStatus().isNoContent();
		String aMano = correo("de-nuevo");
		invitarAMano(escuela, aMano);
		enLista(aula, suspendido);
		enLista(aula, baja);
		enLista(aula, anulada);
		enLista(aula, aMano);
		int suspendidoAntes = mails.countTo(suspendido);
		int bajaAntes = mails.countTo(baja);
		int anuladaAntes = mails.countTo(anulada);
		encolar(aula);

		sender.sendBatch();

		assertThat(estado(aula, suspendido)).isEqualTo("CANNOT_INVITE");
		assertThat(estado(aula, baja)).isEqualTo("CANNOT_INVITE");
		assertThat(mails.countTo(suspendido)).isEqualTo(suspendidoAntes);
		assertThat(mails.countTo(baja)).isEqualTo(bajaAntes);
		assertThat(cuentas(escuela, baja)).hasSize(1);
		assertThat(estado(aula, anulada)).isEqualTo("INVITED");
		assertThat(mails.countTo(anulada)).isEqualTo(anuladaAntes + 1);
		assertThat(estado(aula, aMano)).isEqualTo("INVITED");
		assertThat(cuentas(escuela, aMano)).containsExactly("STUDENT PENDING_EMAIL");
	}

	@Test
	void quien_ya_tiene_inscripcion_activa_o_fue_retirado_no_se_encola_ni_se_invita() {
		Aula aula = aula();
		Cursos.Cuenta inside = cursos.cuenta(aula.escuela(), Role.STUDENT, "Adentro");
		Cursos.Cuenta gone = cursos.cuenta(aula.escuela(), Role.STUDENT, "Retirado");
		inscribir(aula, inside, "1");
		UUID enrollment = inscribir(aula, gone, "2");
		post(aula.docente(), "/enrollments/{id}/approve", Map.of("reason", "ok"), enrollment).expectStatus().isOk();
		post(aula.docente(), "/enrollments/{id}/withdraw", Map.of("reason", "Se fue"), enrollment).expectStatus()
				.isOk();
		List<String> emails = List.of(correoDe(inside), correoDe(gone));
		List<UUID> rows = emails.stream().map(email -> enLista(aula, email)).toList();
		int before = emails.stream().mapToInt(mails::countTo).sum();

		assertThat(encolar(aula, rows)).isZero();
		assertThat(encolar(aula)).isZero();
		// Una fila que quedó en cola y cuyo correo se inscribió sin usarla: tampoco sale.
		jdbc.update("update courses_roster_entry set status = 'QUEUED', queued_at = now() where cohort_id = ?",
				aula.cohort());

		assertThat(sender.sendBatch()).isZero();
		assertThat(emails.stream().mapToInt(mails::countTo).sum()).isEqualTo(before);
		assertThat(estados(aula)).containsOnly("NOT_INVITED");
	}

	@Test
	void si_la_cohorte_se_archiva_lo_encolado_no_sale() {
		Aula aula = aula();
		String email = correo("archivada");
		enLista(aula, email);
		encolar(aula);
		post(aula.docente(), "/cohorts/{id}/archive", Map.of(), aula.cohort()).expectStatus().isOk();

		assertThat(sender.sendBatch()).isZero();
		assertThat(mails.countTo(email)).isZero();
		assertThat(estados(aula)).containsExactly("NOT_INVITED");
	}

	@Test
	void activada_se_muestra_solo_en_las_invitadas_y_no_se_guarda() {
		Aula aula = aula();
		Cursos.Cuenta invited = cursos.cuenta(aula.escuela(), Role.STUDENT, "Invitada");
		Cursos.Cuenta impossible = cursos.cuenta(aula.escuela(), Role.STUDENT, "Imposible");
		String activo = correoDe(invited);
		String suspendido = correoDe(impossible);
		jdbc.update("update identity_account set status = 'SUSPENDED' where id = ?", impossible.id());
		String pendiente = correo("sin-activar");
		enLista(aula, activo);
		enLista(aula, suspendido);
		enLista(aula, pendiente);
		encolar(aula);
		sender.sendBatch();

		Map<Object, Object> shown = new HashMap<>();
		items(get(aula.docente(), "/cohorts/{id}/roster", aula.cohort()).expectStatus().isOk())
				.forEach(row -> shown.put(row.get("email"), row.get("status")));

		assertThat(shown).containsEntry(activo, "ACTIVATED").containsEntry(suspendido, "CANNOT_INVITE")
				.containsEntry(pendiente, "INVITED");
		assertThat(estado(aula, activo)).isEqualTo("INVITED");
		get(aula.docente(), "/cohorts/{id}/roster?status=ACTIVATED", aula.cohort()).expectStatus().isBadRequest();
	}

	/** El 409 real: alguien crea la cuenta a mano mientras la tarea la está creando. */
	@Test
	void ante_una_invitacion_a_mano_a_la_vez_reintenta_y_la_fila_queda_invitada() throws Exception {
		Aula aula = aula();
		String email = correo("carrera");
		enLista(aula, email);
		encolar(aula);
		TestUser admin = aula.escuela().user(Role.ADMIN);
		AuthenticatedUser inviter = new AuthenticatedUser(admin.id(), aula.escuela().id(), UUID.randomUUID(), "ADMIN",
				Set.of(), false);
		ExecutorService threads = Executors.newSingleThreadExecutor();
		try {
			Future<Integer> job = TenantScope.call(aula.escuela().id(), () -> transaction.execute(tx -> {
				invitations.invite(inviter, email, "A", "Mano", "STUDENT");
				Future<Integer> pending = threads.submit(sender::sendBatch);
				hasta(() -> frenados("identity_account") > 0);
				return pending;
			}));

			assertThat(job.get(30, TimeUnit.SECONDS)).isEqualTo(1);
		} finally {
			threads.shutdownNow();
		}
		assertThat(estado(aula, email)).isEqualTo("INVITED");
		assertThat(cuentas(aula.escuela(), email)).containsExactly("STUDENT PENDING_EMAIL");
	}

	@Test
	void ante_un_choque_de_datos_reintenta_una_sola_vez() {
		Aula aula = aula();
		String once = correo("choca-una");
		String always = correo("choca-siempre");
		enLista(aula, once);
		enLista(aula, always);
		encolar(aula);
		jdbc.execute("create sequence prueba_choques");
		falla(once, "23505", "if nextval('prueba_choques') > 1 then return new; end if;");
		falla(always, "23505", "");
		try {
			assertThat(sender.sendBatch()).isEqualTo(1);
		} finally {
			sinFallas();
			jdbc.execute("drop sequence prueba_choques");
		}

		assertThat(estado(aula, once)).isEqualTo("INVITED");
		assertThat(mails.countTo(once)).isEqualTo(1);
		assertThat(estado(aula, always)).isEqualTo("CANNOT_INVITE");
		assertThat(mails.countTo(always)).isZero();
	}

	/** La marca va con la cuenta y el correo: si no se puede guardar, no queda ninguno de los tres. */
	@Test
	void lo_que_falla_al_marcar_la_fila_no_deja_cuenta_ni_correo_ni_frena_a_las_demas() {
		Aula aula = aula();
		String broken = correo("rota");
		String good = correo("sana");
		enLista(aula, broken);
		enLista(aula, good);
		encolar(aula);
		falla(broken, "P0001", "");
		try {
			assertThat(sender.sendBatch()).isEqualTo(1);
		} finally {
			sinFallas();
		}

		assertThat(cuentas(aula.escuela(), broken)).isEmpty();
		assertThat(mails.countTo(broken)).isZero();
		assertThat(estado(aula, broken)).isEqualTo("CANNOT_INVITE");
		assertThat(estado(aula, good)).isEqualTo("INVITED");
	}

	@Test
	void si_la_base_se_cae_la_fila_sigue_en_cola_y_sale_despues() {
		Aula aula = aula();
		String email = correo("corte");
		enLista(aula, email);
		encolar(aula);
		falla(email, "57014", "");
		try {
			assertThat(sender.sendBatch()).isZero();
		} finally {
			sinFallas();
		}
		assertThat(estado(aula, email)).isEqualTo("QUEUED");
		assertThat(cuentas(aula.escuela(), email)).isEmpty();

		assertThat(sender.sendBatch()).isEqualTo(1);
		assertThat(mails.countTo(email)).isEqualTo(1);
		assertThat(cuentas(aula.escuela(), email)).hasSize(1);
	}

	/** La confirmación tiene la fila: la tarea la saltea sin esperar y después no hay nada que mandar. */
	@Test
	void mientras_el_alumno_confirma_la_tarea_saltea_su_fila() throws Exception {
		Aula aula = aula();
		Cursos.Cuenta student = cursos.cuenta(aula.escuela(), Role.STUDENT, "Confirmando");
		String email = correoDe(student);
		enLista(aula, email);
		encolar(aula);
		int before = mails.countTo(email);
		AuthenticatedUser user = new AuthenticatedUser(student.id(), aula.escuela().id(), UUID.randomUUID(), "STUDENT",
				Set.of(), false);
		ExecutorService threads = Executors.newSingleThreadExecutor();
		try {
			TenantScope.run(aula.escuela().id(), () -> transaction.executeWithoutResult(tx -> {
				enrollments.enroll(user, aula.code(), "700");
				try {
					assertThat(threads.submit(sender::sendBatch).get(20, TimeUnit.SECONDS)).isZero();
				} catch (Exception e) {
					throw new IllegalStateException(e);
				}
			}));
		} finally {
			threads.shutdownNow();
		}
		assertThat(sender.sendBatch()).isZero();
		assertThat(mails.countTo(email)).isEqualTo(before);
		assertThat(estado(aula, email)).isEqualTo("ENROLLED");
	}

	/** La tarea tiene la fila: la confirmación la espera y la usa igual. */
	@Test
	void una_confirmacion_que_llega_mientras_se_envia_espera_la_fila() throws Exception {
		Aula aula = aula();
		Cursos.Cuenta student = cursos.cuenta(aula.escuela(), Role.STUDENT, "Enviando");
		String email = correoDe(student);
		enLista(aula, email);
		encolar(aula);
		int before = mails.countTo(email);
		ExecutorService threads = Executors.newFixedThreadPool(2);
		try {
			List<Future<Integer>> both = new ArrayList<>();
			transaction.executeWithoutResult(tx -> {
				// La tarea queda con la fila tomada, esperando la organización.
				jdbc.queryForList("select id from identity_organization where id = ? for update",
						aula.escuela().id());
				both.add(threads.submit(sender::sendBatch));
				hasta(() -> frenados("identity_organization") > 0);
				both.add(threads.submit(() -> post(student.client(), "/enrollments",
						Map.of("invitationCode", aula.code(), "studentNumber", "800"))
						.returnResult(Void.class).getStatus().value()));
				hasta(() -> frenados("") > 1);
			});
			assertThat(both.get(0).get(30, TimeUnit.SECONDS)).isEqualTo(1);
			assertThat(both.get(1).get(30, TimeUnit.SECONDS)).isEqualTo(201);
		} finally {
			threads.shutdownNow();
		}
		assertThat(mails.countTo(email)).isEqualTo(before + 1);
		assertThat(estado(aula, email)).isEqualTo("ENROLLED");
	}

	private record Aula(TestOrganization escuela, RestTestClient docente, UUID cohort, String code) {

		Aula(TestOrganization escuela, RestTestClient docente, UUID cohort) {
			this(escuela, docente, cohort, null);
		}
	}

	private Aula aula() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Activa activa = cursos.cohorteActiva(escuela, docente);
		return new Aula(escuela, docente, activa.id(), activa.code());
	}

	/** Las organizaciones de prueba repiten los correos: cada fila usa uno propio. */
	private static String correo(String nombre) {
		return nombre + "-" + UUID.randomUUID() + "@example.com";
	}

	private String correoDe(Cursos.Cuenta cuenta) {
		return jdbc.queryForObject("select email from identity_account where id = ?", String.class, cuenta.id());
	}

	private static UUID enLista(Aula aula, String email) {
		return id(post(aula.docente(), "/cohorts/{id}/roster",
				Map.of("email", email, "firstNames", "Persona", "lastNames", "Listada"), aula.cohort())
				.expectStatus().isCreated());
	}

	private void llenar(Aula aula, int cuantas) {
		jdbc.update("""
				insert into courses_roster_entry (id, version, organization_id, cohort_id, email, first_names,
				    last_names, status, created_by, created_at)
				select gen_random_uuid(), 0, organization_id, id, 'relleno' || n || '-' || id || '@example.com',
				    'Ana', 'Paz', 'NOT_INVITED', created_by, now()
				from courses_cohort, generate_series(1, ?) n where id = ?""", cuantas, aula.cohort());
	}

	private static int encolar(Aula aula) {
		return (int) body(post(aula.docente(), INVITATIONS, Map.of(), aula.cohort()).expectStatus().isEqualTo(202))
				.get("queued");
	}

	private static int encolar(Aula aula, List<UUID> entries) {
		return (int) body(post(aula.docente(), INVITATIONS, Map.of("entryIds", entries), aula.cohort())
				.expectStatus().isEqualTo(202)).get("queued");
	}

	private void invitarAMano(TestOrganization escuela, String email) {
		escuela.as(Role.ADMIN).post().uri("/api/v1/accounts/invitations").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("email", email, "firstNames", "Persona", "lastNames", "Invitada", "role", "STUDENT"))
				.exchange().expectStatus().isCreated();
	}

	private UUID inscribir(Aula aula, Cursos.Cuenta student, String number) {
		return id(post(student.client(), "/enrollments",
				Map.of("invitationCode", aula.code(), "studentNumber", number)).expectStatus().isCreated());
	}

	private List<String> estados(Aula aula) {
		return estados(aula.cohort());
	}

	private List<String> estados(UUID cohort) {
		return jdbc.queryForList("select status from courses_roster_entry where cohort_id = ?", String.class, cohort);
	}

	private String estado(Aula aula, String email) {
		return jdbc.queryForObject("select status from courses_roster_entry where cohort_id = ? and email = ?",
				String.class, aula.cohort(), email);
	}

	private UUID fila(Aula aula, String email) {
		return jdbc.queryForObject("select id from courses_roster_entry where cohort_id = ? and email = ?",
				UUID.class, aula.cohort(), email);
	}

	private int contar(Aula aula, String status) {
		return (int) estados(aula).stream().filter(status::equals).count();
	}

	private List<Integer> mandadosA(Aula... aulas) {
		List<Integer> counts = new ArrayList<>();
		for (Aula aula : aulas) {
			jdbc.queryForList("select email from courses_roster_entry where cohort_id = ?", String.class,
					aula.cohort()).forEach(email -> counts.add(mails.countTo(email)));
		}
		return counts;
	}

	private List<String> cuentas(TestOrganization escuela, String email) {
		return jdbc.queryForList("select role || ' ' || status from identity_account where organization_id = ? "
				+ "and email = ?", String.class, escuela.id(), email);
	}

	/** Como si hubiera pasado el minuto del tope. */
	private void pasaUnMinuto() {
		jdbc.update("update courses_invitation_slot set used_at = used_at - interval '61 seconds'");
	}

	private void pasaLaVentanaDeAvisos() {
		pasaUnMinuto();
		jdbc.update("update courses_invitation_notice set window_started_at = window_started_at - interval '15 minutes'");
	}

	private static Map<String, Object> mostrado(Aula aula, String email) {
		return items(get(aula.docente(), "/cohorts/{id}/roster", aula.cohort()).expectStatus().isOk()).stream()
				.filter(row -> email.equals(row.get("email"))).findFirst().orElseThrow();
	}

	/** La base rechaza marcar como invitada la fila de ese correo. */
	private void falla(String email, String sqlState, String before) {
		String name = "prueba_falla_" + UUID.randomUUID().toString().replace("-", "");
		jdbc.execute("create function " + name + "() returns trigger language plpgsql as $$ begin " + before
				+ " raise exception 'falla de prueba' using errcode = '" + sqlState + "'; end $$");
		jdbc.execute("create trigger " + name + " before update on courses_roster_entry for each row when "
				+ "(new.email = '" + email + "' and new.status = 'INVITED') execute function " + name + "()");
	}

	private void sinFallas() {
		jdbc.queryForList("select proname from pg_proc where proname like 'prueba_falla_%'", String.class)
				.forEach(name -> jdbc.execute("drop function " + name + "() cascade"));
	}

	private int frenados(String table) {
		// Dentro de una transacción la vista de actividad queda congelada en la primera lectura.
		jdbc.execute("select pg_stat_clear_snapshot()");
		return jdbc.queryForObject("select count(*) from pg_stat_activity where datname = current_database()"
				+ " and wait_event_type = 'Lock' and query ilike ?", Integer.class, "%" + table + "%");
	}

	private static void hasta(BooleanSupplier condition) {
		for (int i = 0; i < 400 && !condition.getAsBoolean(); i++) {
			try {
				Thread.sleep(25);
			} catch (InterruptedException e) {
				throw new IllegalStateException(e);
			}
		}
		assertThat(condition.getAsBoolean()).as("lo que se esperaba").isTrue();
	}

	private static void esperar(CountDownLatch latch) {
		try {
			latch.await(30, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
