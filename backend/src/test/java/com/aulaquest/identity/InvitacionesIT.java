package com.aulaquest.identity;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.domain.SecretToken;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.SentMails;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/** Invitar por correo, y lo que una cuenta pendiente todavía no puede hacer. */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class InvitacionesIT {

	private static final String PROBLEM = "urn:aulaquest:problem:";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final SentMails mails;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	InvitacionesIT(RestTestClient http, TestOrganizations organizations, SentMails mails, JdbcTemplate jdbc,
			PlatformTransactionManager transactions) {
		this.http = http;
		this.organizations = organizations;
		this.mails = mails;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Test
	void un_administrador_invita_un_docente_y_el_token_solo_viaja_en_el_correo(CapturedOutput output) {
		TestOrganization escuela = organizations.create();
		String email = emailDe(escuela, "docente.nuevo");

		String body = new String(invite(escuela.as(Role.ADMIN), "  " + email.toUpperCase() + " ", "PROFESSOR")
				.expectStatus().isCreated()
				.expectHeader().exists("Location")
				.expectBody()
				.jsonPath("$.email").isEqualTo(email)
				.jsonPath("$.role").isEqualTo("PROFESSOR")
				.jsonPath("$.status").isEqualTo("PENDING_EMAIL")
				.returnResult().getResponseBody());

		assertThat(mails.lastLinkTo(email))
				.startsWith("https://app.aulaquest.test/o/" + escuela.slug() + "/activate?token=");
		String token = mails.lastTokenTo(email);
		Map<String, Object> saved = jdbc.queryForMap("""
				select t.token_hash, t.purpose, extract(epoch from (t.expires_at - t.created_at))::bigint as seconds
				from identity_one_time_token t join identity_account a on a.id = t.account_id
				where a.organization_id = ? and a.email = ?""", escuela.id(), email);
		assertThat(saved).containsEntry("token_hash", SecretToken.hash(token))
				.containsEntry("purpose", "ACTIVATION")
				.containsEntry("seconds", 7L * 24 * 60 * 60);
		assertThat(body).doesNotContain(token, "activate?token");
		assertThat(output.getAll()).doesNotContain(token, "activate?token");

		// La cuenta pendiente no entra con ninguna clave, y su hash cuesta lo mismo que el de cualquier cuenta.
		for (String password : List.of("clave de prueba", "otra clave cualquiera", token)) {
			escuela.login(email, password)
					.expectStatus().isUnauthorized()
					.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "invalid-credentials");
		}
		assertThat(jdbc.queryForList("select distinct left(password_hash, 7) from identity_account where organization_id = ?",
				String.class, escuela.id())).hasSize(1);
	}

	@Test
	void docente_y_alumno_no_invitan_y_el_gestor_no_invita_administradores() {
		TestOrganization escuela = organizations.create();
		String email = emailDe(escuela, "nadie");

		for (Role role : List.of(Role.PROFESSOR, Role.STUDENT)) {
			expectForbidden(invite(escuela.as(role), email, "STUDENT"));
		}
		expectForbidden(invite(escuela.as(Role.GESTOR), email, "ADMIN"));

		assertThat(mails.countTo(email)).isZero();
		assertThat(accountsWith(escuela, email)).isZero();
		invite(escuela.as(Role.GESTOR), email, "STUDENT").expectStatus().isCreated();
	}

	@Test
	void un_correo_repetido_es_409_sin_correo_nuevo_y_en_otra_organizacion_es_otra_cuenta() {
		TestOrganization escuela = organizations.create();
		TestOrganization otra = organizations.create();
		String email = emailDe(escuela, "repetido");
		invite(escuela.as(Role.ADMIN), email, "STUDENT").expectStatus().isCreated();

		expectConflict(invite(escuela.as(Role.ADMIN), email, "STUDENT"))
				.jsonPath("$.detail").isEqualTo("Ya hay una invitación pendiente para ese email: reenviala.");
		expectConflict(invite(escuela.as(Role.ADMIN), escuela.user(Role.PROFESSOR).email(), "PROFESSOR"))
				.jsonPath("$.detail").isEqualTo("Ya existe una cuenta con ese email.");
		// El alta directa tampoco pisa una invitación pendiente.
		expectConflict(escuela.as(Role.ADMIN).post().uri("/api/v1/accounts")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("email", email, "firstNames", "Otra", "lastNames", "Persona", "password",
						"clave inicial de la cuenta"))
				.exchange());
		assertThat(mails.countTo(email)).isEqualTo(1);

		invite(otra.as(Role.ADMIN), email, "STUDENT").expectStatus().isCreated();
	}

	@Test
	void los_topes_el_rol_y_los_dominios_de_la_organizacion() {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);
		admin.put().uri("/api/v1/administration/parameters/PAR-26")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("value", List.of("escuela.test")))
				.exchange().expectStatus().isOk();

		expectInvalid(invite(admin, "alguien@otra.test", "STUDENT"));
		expectInvalid(invite(admin, "alguien@otra.test@escuela.test", "STUDENT"));
		expectInvalid(invite(admin, "a".repeat(243) + "@escuela.test", "STUDENT"));
		expectInvalid(invite(admin, "rol@escuela.test", "student"));
		expectInvalid(invite(admin, "rol@escuela.test", "0"));
		expectInvalid(invite(admin, "largo@escuela.test", "STUDENT", "n".repeat(101), "Apellido"));
		expectInvalid(invite(admin, "largo@escuela.test", "STUDENT", "Nombre", "a".repeat(101)));

		// El máximo se mide ya normalizado: con espacios alrededor y en mayúsculas entra igual.
		String email = "a".repeat(242) + "@escuela.test";
		assertThat(email).hasSize(255);
		invite(admin, "  " + email.toUpperCase() + "  ", "STUDENT", " " + "n".repeat(100) + " ", "a".repeat(100))
				.expectStatus().isCreated()
				.expectBody().jsonPath("$.email").isEqualTo(email);
		assertThat(mails.countTo(email)).isEqualTo(1);
	}

	/** Los dos pedidos pasan la consulta antes de que exista la cuenta: decide el índice único. */
	@Test
	void dos_invitaciones_a_la_vez_dejan_una_sola_cuenta_y_un_solo_enlace() throws Exception {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);
		RestTestClient gestor = escuela.as(Role.GESTOR);
		String email = emailDe(escuela, "a.la.vez");
		CountDownLatch taken = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		ExecutorService threads = Executors.newFixedThreadPool(3);
		try {
			// Una fila con el mismo correo sin confirmar frena los dos insert; al deshacerla compiten entre ellos.
			Future<?> holder = threads.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.update("""
						insert into identity_account (id, version, organization_id, email, first_names, last_names, role,
						status, password_hash, must_change_password, created_at)
						values (gen_random_uuid(), 0, ?, ?, 'x', 'x', 'STUDENT', 'PENDING_EMAIL', 'x', false, now())""",
						escuela.id(), email);
				taken.countDown();
				try {
					release.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
				tx.setRollbackOnly();
			}));
			assertThat(taken.await(10, TimeUnit.SECONDS)).isTrue();
			Future<String> first = threads.submit(() -> outcome(invite(admin, email, "STUDENT")));
			Future<String> second = threads.submit(() -> outcome(invite(gestor, email, "STUDENT")));
			for (int i = 0; i < 200 && insertsWaiting() < 2; i++) {
				Thread.sleep(25);
			}
			assertThat(insertsWaiting()).as("los dos pedidos esperan el índice").isEqualTo(2);
			release.countDown();
			holder.get(10, TimeUnit.SECONDS);

			assertThat(List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
					.containsExactlyInAnyOrder("201", "409 Ya existe una cuenta con ese email.");
		} finally {
			release.countDown();
			threads.shutdownNow();
		}
		assertThat(accountsWith(escuela, email)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from identity_one_time_token where organization_id = ?",
				Integer.class, escuela.id())).isEqualTo(1);
		assertThat(mails.countTo(email)).isEqualTo(1);
	}

	/** Hasta que se pueda reenviar la invitación, la recuperación de clave no toca una cuenta pendiente. */
	@Test
	void la_recuperacion_de_clave_no_sirve_para_una_cuenta_pendiente() {
		TestOrganization escuela = organizations.create();
		String email = emailDe(escuela, "pendiente");
		invite(escuela.as(Role.ADMIN), email, "STUDENT").expectStatus().isCreated();

		requestReset(escuela, email).expectStatus().isNoContent().expectBody().isEmpty();
		assertThat(mails.countTo(email)).isEqualTo(1);

		// Un enlace de clave pedido cuando la cuenta no estaba pendiente tampoco sirve.
		String alumno = escuela.user(Role.STUDENT).email();
		requestReset(escuela, alumno).expectStatus().isNoContent();
		jdbc.update("update identity_account set status = 'PENDING_EMAIL' where id = ?", escuela.user(Role.STUDENT).id());
		http.post().uri("/api/v1/auth/password/reset/confirm")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("token", mails.lastTokenTo(alumno), "newPassword", "una clave nueva y larga"))
				.exchange()
				.expectStatus().isBadRequest()
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "invalid-link");
	}

	private static String emailDe(TestOrganization organization, String name) {
		return name + "@" + organization.slug() + ".test";
	}

	private static RestTestClient.ResponseSpec invite(RestTestClient as, String email, String role) {
		return invite(as, email, role, "Persona", "Invitada");
	}

	private static RestTestClient.ResponseSpec invite(RestTestClient as, String email, String role, String firstNames,
			String lastNames) {
		return as.post().uri("/api/v1/accounts/invitations")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("email", email, "firstNames", firstNames, "lastNames", lastNames, "role", role))
				.exchange();
	}

	private RestTestClient.ResponseSpec requestReset(TestOrganization organization, String email) {
		return http.post().uri("/api/v1/auth/password/reset")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("organization", organization.slug(), "email", email))
				.exchange();
	}

	/** El status y, si no salió bien, el detalle del error. */
	private static String outcome(RestTestClient.ResponseSpec response) {
		var result = response.returnResult(new ParameterizedTypeReference<Map<String, Object>>() { });
		int status = result.getStatus().value();
		return status == 201 ? "201" : status + " " + result.getResponseBody().get("detail");
	}

	private static void expectForbidden(RestTestClient.ResponseSpec response) {
		response.expectStatus().isForbidden().expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "forbidden");
	}

	private static void expectInvalid(RestTestClient.ResponseSpec response) {
		response.expectStatus().isBadRequest().expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "validation-error");
	}

	private static RestTestClient.BodyContentSpec expectConflict(RestTestClient.ResponseSpec response) {
		return response.expectStatus().isEqualTo(409).expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "conflict");
	}

	private int accountsWith(TestOrganization organization, String email) {
		return jdbc.queryForObject("select count(*) from identity_account where organization_id = ? and email = ?",
				Integer.class, organization.id(), email);
	}

	private int insertsWaiting() {
		return jdbc.queryForObject("select count(*) from pg_stat_activity where datname = current_database()"
				+ " and wait_event_type = 'Lock' and query ilike 'insert into identity_account%'", Integer.class);
	}
}
