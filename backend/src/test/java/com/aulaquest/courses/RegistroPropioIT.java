package com.aulaquest.courses;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.courses.application.RosterSender;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.application.RegistrationService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.SentMails;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.courses.Cursos.id;
import static com.aulaquest.courses.Cursos.post;
import static org.assertj.core.api.Assertions.assertThat;

/** El registro con el código de la cohorte, sin sesión. Criterios 12 a 14, y 21 en el registro. */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class RegistroPropioIT {

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final Cursos cursos;
	private final RosterSender sender;
	private final SentMails mails;
	private final ExecutorService queue;
	private final JdbcTemplate jdbc;

	@Autowired
	RegistroPropioIT(RestTestClient http, TestOrganizations organizations, AccountService accounts,
			OrganizationSettings settings, RosterSender sender, SentMails mails,
			@Qualifier(RegistrationService.QUEUE) ExecutorService queue, JdbcTemplate jdbc) {
		this.http = http;
		this.organizations = organizations;
		this.cursos = new Cursos(accounts, settings, http);
		this.sender = sender;
		this.mails = mails;
		this.queue = queue;
		this.jdbc = jdbc;
	}

	@BeforeEach
	void sin_nada_pendiente() {
		jdbc.update("update courses_roster_entry set status = 'NOT_INVITED' where status = 'QUEUED'");
		jdbc.update("update courses_invitation_slot set used_at = null");
	}

	@Test
	void todos_los_casos_reciben_la_misma_respuesta() {
		Aula aula = aula();
		Aula archived = aula();
		String listed = correo("en-lista");
		enLista(aula, listed);
		String inArchived = correo("archivada");
		enLista(archived, inArchived);
		post(archived.docente(), "/cohorts/{id}/archive", Map.of(), archived.cohort()).expectStatus().isOk();
		String active = cuenta(aula, "Activa", "ACTIVE");
		String suspended = cuenta(aula, "Suspendida", "SUSPENDED");
		String gone = baja(aula);
		for (String email : List.of(active, suspended, gone)) {
			enLista(aula, email);
		}

		List<String> answers = new ArrayList<>();
		answers.add(respuesta(pedir(aula, listed)));
		answers.add(respuesta(pedir(aula, correo("afuera"))));
		answers.add(respuesta(pedir(aula.escuela(), "NOEXISTE22", listed + "x")));
		answers.add(respuesta(pedir(aula.escuela(), "un código raro ; --", correo("raro"))));
		answers.add(respuesta(pedir(archived, inArchived)));
		answers.add(respuesta(pedir(aula, active)));
		answers.add(respuesta(pedir(aula, suspended)));
		answers.add(respuesta(pedir(aula, gone)));
		String full = correo("cola-llena");
		enLista(aula, full);
		llenarLaCola(() -> answers.add(respuesta(pedir(aula, full))));
		// Está en la lista y aun así se descartó: con la cola llena no se busca dentro del pedido.
		assertThat(estado(aula, full)).isEqualTo("NOT_INVITED");

		assertThat(answers).hasSize(9).containsOnly(answers.getFirst());
		assertThat(answers.getFirst()).startsWith("202 ACCEPTED []");
	}

	@Test
	void la_respuesta_sale_antes_de_buscar_nada() throws Exception {
		Aula aula = aula();
		String email = correo("antes");
		enLista(aula, email);
		CountDownLatch release = new CountDownLatch(1);
		queue.execute(() -> esperar(release));
		try {
			pedir(aula, "  " + email.toUpperCase() + " ").expectStatus().isAccepted();

			assertThat(estado(aula, email)).isEqualTo("NOT_INVITED");
		} finally {
			release.countDown();
		}
		terminar();
		assertThat(estado(aula, email)).isEqualTo("QUEUED");
	}

	@Test
	void quien_esta_en_la_lista_recibe_un_correo_y_queda_un_solo_enlace_aunque_pida_dos_veces_a_la_vez()
			throws Exception {
		Aula aula = aula();
		String email = correo("dos-veces");
		enLista(aula, email);
		ExecutorService threads = Executors.newFixedThreadPool(2);
		try {
			Future<?> one = threads.submit(() -> pedir(aula, email).expectStatus().isAccepted());
			Future<?> two = threads.submit(() -> pedir(aula, email).expectStatus().isAccepted());
			one.get(30, TimeUnit.SECONDS);
			two.get(30, TimeUnit.SECONDS);
		} finally {
			threads.shutdownNow();
		}
		atender();

		assertThat(mails.countTo(email)).isEqualTo(1);
		assertThat(mails.lastLinkTo(email)).contains("/activate?token=");
		assertThat(enlaces(aula, email)).isEqualTo(1);
		assertThat(estado(aula, email)).isEqualTo("INVITED");

		// Pendiente: otro pedido manda un enlace nuevo y el anterior deja de servir.
		String first = mails.lastTokenTo(email);
		pedir(aula, email).expectStatus().isAccepted();
		atender();
		assertThat(mails.countTo(email)).isEqualTo(2);
		assertThat(mails.lastTokenTo(email)).isNotEqualTo(first);
		assertThat(enlaces(aula, email)).isEqualTo(1);
		http.post().uri("/api/v1/auth/activation").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("token", mails.lastTokenTo(email), "password", "una clave nueva y larga"))
				.exchange().expectStatus().isNoContent();
	}

	@Test
	void registrarse_no_le_gasta_al_administrador_los_reenvios() {
		Aula aula = aula();
		String email = correo("pendiente");
		aula.escuela().as(Role.ADMIN).post().uri("/api/v1/accounts/invitations").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("email", email, "firstNames", "Persona", "lastNames", "Invitada", "role", "STUDENT"))
				.exchange().expectStatus().isCreated();
		enLista(aula, email);

		for (int i = 0; i < 3; i++) {
			pedir(aula, email).expectStatus().isAccepted();
			atender();
		}
		assertThat(mails.countTo(email)).isEqualTo(4);

		UUID account = jdbc.queryForObject("select id from identity_account where organization_id = ? and email = ?",
				UUID.class, aula.escuela().id(), email);
		aula.escuela().as(Role.ADMIN).post().uri("/api/v1/accounts/{id}/invitation", account).exchange()
				.expectStatus().isNoContent();
		assertThat(mails.countTo(email)).isEqualTo(5);
	}

	@Test
	void fuera_de_la_lista_suspendida_o_dada_de_baja_no_hay_cuenta_ni_correo() {
		Aula aula = aula();
		Aula other = aula();
		String outside = correo("de-otra-lista");
		enLista(other, outside);
		String suspended = cuenta(aula, "Suspendida", "SUSPENDED");
		String gone = baja(aula);
		enLista(aula, suspended);
		enLista(aula, gone);
		int suspendedBefore = mails.countTo(suspended);
		int goneBefore = mails.countTo(gone);

		for (String email : List.of(outside, suspended, gone)) {
			pedir(aula, email).expectStatus().isAccepted();
		}
		atender();

		assertThat(mails.countTo(outside)).isZero();
		assertThat(mails.countTo(suspended)).isEqualTo(suspendedBefore);
		assertThat(mails.countTo(gone)).isEqualTo(goneBefore);
		assertThat(cuentas(aula, outside)).isZero();
		assertThat(cuentas(aula, gone)).isEqualTo(1);
		assertThat(estado(aula, gone)).isEqualTo("CANNOT_INVITE");
		assertThat(estado(other, outside)).isEqualTo("NOT_INVITED");
	}

	@Test
	void quien_fue_retirado_de_la_cohorte_no_vuelve_a_la_cola() {
		Aula aula = aula();
		Cursos.Cuenta student = cursos.cuenta(aula.escuela(), Role.STUDENT, "Retirado");
		String email = correoDe(student.id());
		UUID enrollment = id(post(student.client(), "/enrollments",
				Map.of("invitationCode", aula.code(), "studentNumber", "1")).expectStatus().isCreated());
		post(aula.docente(), "/enrollments/{id}/approve", Map.of("reason", "ok"), enrollment).expectStatus().isOk();
		post(aula.docente(), "/enrollments/{id}/withdraw", Map.of("reason", "Se fue"), enrollment).expectStatus()
				.isOk();
		enLista(aula, email);

		pedir(aula, email).expectStatus().isAccepted();
		terminar();

		assertThat(estado(aula, email)).isEqualTo("NOT_INVITED");
	}

	@Test
	void el_cuarto_pedido_para_un_correo_es_429_este_o_no_en_la_lista() {
		Aula aula = aula();
		String listed = correo("insiste");
		enLista(aula, listed);

		for (String email : List.of(listed, correo("insiste-afuera"))) {
			for (int i = 0; i < 3; i++) {
				pedir(aula, email).expectStatus().isAccepted();
			}
			pedir(aula, email.toUpperCase()).expectStatus().isEqualTo(429).expectHeader().exists("Retry-After");
		}
	}

	@Test
	void una_organizacion_que_no_existe_es_404_y_lo_que_no_es_un_pedido_400() {
		Aula aula = aula();

		pedir("no-existe", aula.code(), correo("x")).expectStatus().isNotFound();
		pedir(aula.escuela(), "", correo("x")).expectStatus().isBadRequest();
		pedir(aula.escuela(), "A".repeat(101), correo("x")).expectStatus().isBadRequest();
		pedir(aula.escuela(), aula.code(), "a".repeat(256)).expectStatus().isBadRequest();
		pedir(aula.escuela(), aula.code(), "a".repeat(255)).expectStatus().isAccepted();
	}

	@Test
	void ante_un_choque_al_invitar_reintenta_y_el_log_no_trae_el_correo(CapturedOutput output) {
		Aula aula = aula();
		String email = correo("reservado");
		enLista(aula, email);
		jdbc.execute("create sequence prueba_registro");
		jdbc.execute("""
				create function prueba_registro() returns trigger language plpgsql as $$ begin
				    if nextval('prueba_registro') > 1 then return new; end if;
				    raise exception 'falla de prueba' using errcode = '23505'; end $$""");
		jdbc.execute("create trigger prueba_registro before update on courses_roster_entry for each row when "
				+ "(new.email = '" + email + "' and new.status = 'INVITED') execute function prueba_registro()");
		try {
			pedir(aula, email).expectStatus().isAccepted();
			atender();
		} finally {
			jdbc.execute("drop function prueba_registro() cascade");
			jdbc.execute("drop sequence prueba_registro");
		}

		assertThat(estado(aula, email)).isEqualTo("INVITED");
		assertThat(mails.countTo(email)).isEqualTo(1);
		assertThat(output.getAll()).doesNotContain(email);
	}

	private record Aula(TestOrganization escuela, RestTestClient docente, UUID cohort, String code) {
	}

	private Aula aula() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Activa activa = cursos.cohorteActiva(escuela, docente);
		return new Aula(escuela, docente, activa.id(), activa.code());
	}

	private static String correo(String nombre) {
		return nombre + "-" + UUID.randomUUID() + "@example.com";
	}

	/** Una cuenta de alumno ya activada, en ese estado. */
	private String cuenta(Aula aula, String apellido, String status) {
		UUID account = cursos.cuenta(aula.escuela(), Role.STUDENT, apellido).id();
		jdbc.update("update identity_account set status = ? where id = ?", status, account);
		return correoDe(account);
	}

	/** El correo de un alumno dado de baja por un administrador. */
	private String baja(Aula aula) {
		Cursos.Cuenta student = cursos.cuenta(aula.escuela(), Role.STUDENT, "Baja");
		String email = correoDe(student.id());
		aula.escuela().as(Role.ADMIN).post().uri("/api/v1/accounts/{id}/deactivation", student.id())
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("currentPassword", aula.escuela().user(Role.ADMIN).password(), "email", email))
				.exchange().expectStatus().isNoContent();
		return email;
	}

	private String correoDe(UUID account) {
		return jdbc.queryForObject("select email from identity_account where id = ?", String.class, account);
	}

	private static void enLista(Aula aula, String email) {
		post(aula.docente(), "/cohorts/{id}/roster",
				Map.of("email", email, "firstNames", "Persona", "lastNames", "Listada"), aula.cohort())
				.expectStatus().isCreated();
	}

	private RestTestClient.ResponseSpec pedir(Aula aula, String email) {
		return pedir(aula.escuela(), aula.code(), email);
	}

	private RestTestClient.ResponseSpec pedir(TestOrganization escuela, String code, String email) {
		return pedir(escuela.slug(), code, email);
	}

	private RestTestClient.ResponseSpec pedir(String slug, String code, String email) {
		return http.post().uri("/api/v1/auth/registration").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("organization", slug, "invitationCode", code, "email", email)).exchange();
	}

	/** Estado, cuerpo y encabezados, sin los que cambian en cualquier pedido. */
	private static String respuesta(RestTestClient.ResponseSpec response) {
		EntityExchangeResult<byte[]> result = response.expectBody().returnResult();
		HttpHeaders headers = new HttpHeaders();
		headers.putAll(result.getResponseHeaders());
		headers.remove(HttpHeaders.DATE);
		headers.remove("X-Request-Id");
		byte[] body = result.getResponseBody();
		return result.getStatus() + " " + (body == null ? "[]" : List.of(new String(body))) + " " + headers;
	}

	/** Espera a que la cola atienda lo que tiene: es de un solo hilo y en orden. */
	private void terminar() {
		for (int attempt = 0;; attempt++) {
			try {
				queue.submit(() -> { }).get(30, TimeUnit.SECONDS);
				return;
			} catch (RejectedExecutionException e) {
				// Todavía está llena: se espera a que haga lugar.
				if (attempt > 400) {
					throw e;
				}
				dormir();
			} catch (Exception e) {
				throw new IllegalStateException(e);
			}
		}
	}

	private static void dormir() {
		try {
			Thread.sleep(25);
		} catch (InterruptedException e) {
			throw new IllegalStateException(e);
		}
	}

	/** La cola y después la tarea de envío. */
	private void atender() {
		terminar();
		jdbc.update("update courses_invitation_slot set used_at = null");
		sender.sendBatch();
	}

	/** Con el hilo ocupado y la cola llena, corre eso, y la vacía. */
	private void llenarLaCola(Runnable meanwhile) {
		terminar();
		CountDownLatch release = new CountDownLatch(1);
		CountDownLatch busy = new CountDownLatch(1);
		queue.execute(() -> {
			busy.countDown();
			esperar(release);
		});
		esperar(busy);
		try {
			for (int i = 0; i < RegistrationService.QUEUE_SIZE; i++) {
				queue.execute(() -> { });
			}
			meanwhile.run();
		} finally {
			release.countDown();
		}
		terminar();
	}

	private static void esperar(CountDownLatch latch) {
		try {
			latch.await(30, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private String estado(Aula aula, String email) {
		return jdbc.queryForObject("select status from courses_roster_entry where cohort_id = ? and email = ?",
				String.class, aula.cohort(), email);
	}

	private int cuentas(Aula aula, String email) {
		return jdbc.queryForObject("select count(*) from identity_account where organization_id = ? and email = ?",
				Integer.class, aula.escuela().id(), email);
	}

	private int enlaces(Aula aula, String email) {
		return jdbc.queryForObject("select count(*) from identity_one_time_token t join identity_account a "
				+ "on a.id = t.account_id where a.organization_id = ? and a.email = ? and t.purpose = 'ACTIVATION' "
				+ "and t.used_at is null", Integer.class, aula.escuela().id(), email);
	}
}
