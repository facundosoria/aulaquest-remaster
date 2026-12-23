package com.aulaquest.identity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.SentMails;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestSession;
import com.aulaquest.testsupport.TestUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/** Suspender, reactivar y dar de baja una cuenta. */
@IntegrationTest
class EstadoDeCuentaIT {

	private static final String PROBLEM = "urn:aulaquest:problem:";
	private static final String PASSWORD = "clave de prueba";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final AccountService accounts;
	private final SentMails mails;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	EstadoDeCuentaIT(RestTestClient http, TestOrganizations organizations, AccountService accounts, SentMails mails,
			JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.http = http;
		this.organizations = organizations;
		this.accounts = accounts;
		this.mails = mails;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Test
	void suspender_corta_las_sesiones_y_reactivar_no_las_devuelve() {
		TestOrganization escuela = organizations.create();
		TestUser docente = escuela.user(Role.PROFESSOR);
		TestSession session = escuela.signIn(Role.PROFESSOR);

		suspension(escuela.as(Role.ADMIN), HttpMethod.POST, docente.id()).expectStatus().isNoContent();

		expectType(me(session), 401, "unauthenticated");
		expectType(refresh(session), 401, "session-closed");
		expectType(escuela.login(docente.email(), PASSWORD), 403, "account-suspended");
		expectType(suspension(escuela.as(Role.ADMIN), HttpMethod.POST, docente.id()), 409, "conflict");

		suspension(escuela.as(Role.ADMIN), HttpMethod.DELETE, docente.id()).expectStatus().isNoContent();

		me(session).expectStatus().isUnauthorized();
		refresh(session).expectStatus().isUnauthorized();
		escuela.login(docente.email(), PASSWORD).expectStatus().isOk();
		expectType(suspension(escuela.as(Role.ADMIN), HttpMethod.DELETE, docente.id()), 409, "conflict");

		assertThat(jdbc.queryForList("select actor_id, account_id, action, previous_value, new_value, "
				+ "created_at is not null as dated from identity_account_change where account_id = ? order by created_at",
				docente.id()))
				.containsExactly(
						Map.of("actor_id", escuela.user(Role.ADMIN).id(), "account_id", docente.id(), "action",
								"SUSPENDED", "previous_value", "ACTIVE", "new_value", "SUSPENDED", "dated", true),
						Map.of("actor_id", escuela.user(Role.ADMIN).id(), "account_id", docente.id(), "action",
								"REACTIVATED", "previous_value", "SUSPENDED", "new_value", "ACTIVE", "dated", true));
	}

	@Test
	void cada_rol_llega_solo_adonde_le_toca_y_nadie_a_si_mismo() {
		TestOrganization escuela = organizations.create();
		TestOrganization otra = organizations.create();
		UUID alumno = escuela.user(Role.STUDENT).id();

		for (Role role : List.of(Role.PROFESSOR, Role.STUDENT)) {
			expectType(suspension(escuela.as(role), HttpMethod.POST, escuela.user(Role.GESTOR).id()), 403, "forbidden");
		}
		for (UUID out : List.of(alumno, escuela.user(Role.ADMIN).id())) {
			expectType(suspension(escuela.as(Role.GESTOR), HttpMethod.POST, out), 403, "forbidden");
			expectType(deactivation(escuela.as(Role.GESTOR), out, PASSWORD, "x@aulaquest.test"), 403, "forbidden");
		}
		for (Role role : List.of(Role.ADMIN, Role.GESTOR)) {
			TestUser self = escuela.user(role);
			expectType(suspension(escuela.as(role), HttpMethod.POST, self.id()), 409, "conflict");
			expectType(deactivation(escuela.as(role), self.id(), PASSWORD, self.email()), 409, "conflict");
		}
		expectType(suspension(escuela.as(Role.ADMIN), HttpMethod.POST, otra.user(Role.PROFESSOR).id()), 404,
				"not-found");
		assertThat(statuses(escuela)).containsOnly("ACTIVE");

		suspension(escuela.as(Role.GESTOR), HttpMethod.POST, escuela.user(Role.PROFESSOR).id()).expectStatus()
				.isNoContent();
		suspension(escuela.as(Role.ADMIN), HttpMethod.POST, alumno).expectStatus().isNoContent();
	}

	/** La máquina de estados dejaría pasar una pendiente a activa: reactivar es solo para la suspendida. */
	@Test
	void una_cuenta_sin_activar_no_se_reactiva_ni_se_suspende_ni_se_da_de_baja() {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);
		String email = "pendiente@" + escuela.slug() + ".test";
		admin.post().uri("/api/v1/accounts/invitations").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("email", email, "firstNames", "Persona", "lastNames", "Invitada", "role", "PROFESSOR"))
				.exchange().expectStatus().isCreated();
		UUID invited = jdbc.queryForObject("select id from identity_account where organization_id = ? and email = ?",
				UUID.class, escuela.id(), email);

		expectType(suspension(admin, HttpMethod.DELETE, invited), 409, "conflict");
		expectType(suspension(admin, HttpMethod.POST, invited), 409, "conflict");
		expectType(deactivation(admin, invited, PASSWORD, email), 409, "conflict");

		assertThat(status(invited)).isEqualTo("PENDING_EMAIL");
	}

	@Test
	void dar_de_baja_pide_la_clave_y_el_correo_libera_el_correo_y_no_borra_la_cuenta() {
		TestOrganization escuela = organizations.create();
		TestUser docente = escuela.user(Role.PROFESSOR);
		TestSession session = escuela.signIn(Role.PROFESSOR);
		http.post().uri("/api/v1/auth/password/reset").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("organization", escuela.slug(), "email", docente.email())).exchange()
				.expectStatus().isNoContent();
		RestTestClient admin = escuela.as(Role.ADMIN);

		expectType(deactivation(admin, docente.id(), PASSWORD, "otro@aulaquest.test"), 400, "validation-error");
		expectType(deactivation(admin, docente.id(), "otra clave", docente.email()), 401, "invalid-credentials");
		assertThat(status(docente.id())).isEqualTo("ACTIVE");

		deactivation(admin, docente.id(), PASSWORD, " " + docente.email().toUpperCase() + " ").expectStatus()
				.isNoContent();

		assertThat(jdbc.queryForMap("select status, deactivated_at is not null as dated from identity_account "
				+ "where id = ?", docente.id())).containsEntry("status", "DEACTIVATED").containsEntry("dated", true);
		me(session).expectStatus().isUnauthorized();
		expectType(escuela.login(docente.email(), PASSWORD), 401, "invalid-credentials");
		assertThat(jdbc.queryForObject("select count(*) from identity_one_time_token where account_id = ?",
				Integer.class, docente.id())).isZero();
		assertThat(jdbc.queryForList("select action from identity_account_change where account_id = ?", String.class,
				docente.id())).containsExactly("DEACTIVATED");
		expectType(deactivation(admin, docente.id(), PASSWORD, docente.email()), 409, "conflict");
		expectType(suspension(admin, HttpMethod.DELETE, docente.id()), 409, "conflict");
		admin.post().uri("/api/v1/accounts/invitations").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("email", docente.email(), "firstNames", "Otra", "lastNames", "Persona", "role", "PROFESSOR"))
				.exchange().expectStatus().isCreated();
	}

	@Test
	void cinco_claves_equivocadas_al_dar_de_baja_frenan() {
		TestOrganization escuela = organizations.create();
		TestUser docente = escuela.user(Role.PROFESSOR);
		for (int i = 0; i < 5; i++) {
			expectType(deactivation(escuela.as(Role.ADMIN), docente.id(), "otra clave", docente.email()), 401,
					"invalid-credentials");
		}
		expectType(deactivation(escuela.as(Role.ADMIN), docente.id(), PASSWORD, docente.email()), 429,
				"too-many-attempts");
		assertThat(status(docente.id())).isEqualTo("ACTIVE");
	}

	@Test
	void con_segundo_factor_dar_de_baja_pide_ademas_un_codigo_propio_y_nuevo() {
		TestOrganization escuela = organizations.create();
		TestUser admin = escuela.user(Role.ADMIN);
		TestUser docente = escuela.user(Role.PROFESSOR);
		RestTestClient signedIn = escuela.as(Role.ADMIN);
		jdbc.update("update identity_organization set email_second_factor = true where id = ?", escuela.id());

		expectType(deactivation(signedIn, docente.id(), PASSWORD, docente.email()), 400, "invalid-code");
		// El desafío de otra cuenta no vale, aunque el código sea el suyo.
		String foreign = challenge(escuela, docente);
		expectType(deactivation(signedIn, docente.id(), PASSWORD, docente.email(), foreign,
				mails.lastCodeTo(docente.email())), 400, "invalid-code");
		String own = challenge(escuela, admin);
		String code = mails.lastCodeTo(admin.email());

		deactivation(signedIn, docente.id(), PASSWORD, docente.email(), own, code).expectStatus().isNoContent();

		expectType(deactivation(signedIn, escuela.user(Role.STUDENT).id(), PASSWORD,
				escuela.user(Role.STUDENT).email(), own, code), 400, "invalid-code");
	}

	@Test
	void dos_administradores_que_se_suspenden_a_la_vez_dejan_uno_activo() throws Exception {
		TestOrganization escuela = organizations.create();
		TestUser first = escuela.user(Role.ADMIN);
		String email = "segundo@" + escuela.slug() + ".test";
		UUID second = TenantScope.call(escuela.id(),
				() -> accounts.provision(email, "Segundo", "Admin", PASSWORD, Role.ADMIN, false).id());
		RestTestClient one = escuela.as(Role.ADMIN);
		TestSession other = TestOrganization.sessionIn(
				escuela.login(email, PASSWORD).expectStatus().isOk().returnResult(Void.class));
		RestTestClient two = http.mutate().defaultCookie(TestSession.ACCESS_COOKIE, other.accessToken()).build();

		List<Integer> results = whileHolding(
				() -> jdbc.queryForList("select id from identity_account where id in (?, ?) for update", first.id(),
						second),
				List.of(() -> statusOf(suspension(one, HttpMethod.POST, second)),
						() -> statusOf(suspension(two, HttpMethod.POST, first.id()))));

		assertThat(results).containsExactlyInAnyOrder(204, 401);
		assertThat(jdbc.queryForObject("select count(*) from identity_account where organization_id = ? "
				+ "and role = 'ADMIN' and status = 'ACTIVE'", Integer.class, escuela.id())).isOne();
	}

	@Test
	void un_login_que_se_cruza_con_la_suspension_no_deja_una_sesion() throws Exception {
		TestOrganization escuela = organizations.create();
		TestUser docente = escuela.user(Role.PROFESSOR);

		// La suspensión sin confirmar: el login todavía lee la cuenta activa y tiene que esperarla.
		List<Integer> results = whileHolding(
				() -> jdbc.update("update identity_account set status = 'SUSPENDED' where id = ?", docente.id()),
				List.of(() -> statusOf(escuela.login(docente.email(), PASSWORD))));

		assertThat(results).containsExactly(403);
		assertThat(sessionsOf(docente.id())).isZero();
	}

	@Test
	void un_codigo_que_se_cruza_con_la_suspension_no_deja_una_sesion() throws Exception {
		TestOrganization escuela = organizations.createWithSecondFactor();
		TestUser docente = escuela.user(Role.PROFESSOR);
		String challenge = challenge(escuela, docente);
		String code = mails.lastCodeTo(docente.email());

		List<Integer> results = whileHolding(
				() -> jdbc.update("update identity_account set status = 'SUSPENDED' where id = ?", docente.id()),
				List.of(() -> statusOf(http.post().uri("/api/v1/auth/2fa/verify").contentType(MediaType.APPLICATION_JSON)
						.body(Map.of("challengeId", challenge, "code", code)).exchange())));

		assertThat(results).containsExactly(400);
		assertThat(sessionsOf(docente.id())).isZero();
	}

	@Test
	void un_gestor_solo_reactiva_a_quien_suspendio_un_gestor() {
		TestOrganization escuela = organizations.create();
		TestUser docente = escuela.user(Role.PROFESSOR);
		RestTestClient admin = escuela.as(Role.ADMIN);
		RestTestClient gestor = escuela.as(Role.GESTOR);

		suspension(admin, HttpMethod.POST, docente.id()).expectStatus().isNoContent();
		expectType(suspension(gestor, HttpMethod.DELETE, docente.id()), 403, "forbidden");
		assertThat(status(docente.id())).isEqualTo("SUSPENDED");
		suspension(admin, HttpMethod.DELETE, docente.id()).expectStatus().isNoContent();

		// Manda la última suspensión, no la primera.
		suspension(gestor, HttpMethod.POST, docente.id()).expectStatus().isNoContent();
		suspension(gestor, HttpMethod.DELETE, docente.id()).expectStatus().isNoContent();
		suspension(admin, HttpMethod.POST, docente.id()).expectStatus().isNoContent();
		expectType(suspension(gestor, HttpMethod.DELETE, docente.id()), 403, "forbidden");
	}

	@Test
	void un_desafio_creado_antes_de_suspender_no_sirve_al_reactivar() {
		TestOrganization escuela = organizations.create();
		TestUser docente = escuela.user(Role.PROFESSOR);
		RestTestClient admin = escuela.as(Role.ADMIN);
		jdbc.update("update identity_organization set email_second_factor = true where id = ?", escuela.id());
		String challenge = challenge(escuela, docente);
		String code = mails.lastCodeTo(docente.email());

		suspension(admin, HttpMethod.POST, docente.id()).expectStatus().isNoContent();
		suspension(admin, HttpMethod.DELETE, docente.id()).expectStatus().isNoContent();

		expectType(verification(challenge, code), 400, "invalid-code");
		assertThat(sessionsOf(docente.id())).isZero();
	}

	@Test
	void la_baja_y_la_confirmacion_de_un_enlace_de_clave_a_la_vez_no_se_traban() throws Exception {
		TestOrganization escuela = organizations.create();
		TestUser docente = escuela.user(Role.PROFESSOR);
		RestTestClient admin = escuela.as(Role.ADMIN);
		http.post().uri("/api/v1/auth/password/reset").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("organization", escuela.slug(), "email", docente.email())).exchange()
				.expectStatus().isNoContent();
		String token = mails.lastTokenTo(docente.email());

		// La baja llega primero a la fila de la cuenta; la confirmación espera detrás, sin tener el enlace.
		List<Integer> results = whileHolding(
				() -> jdbc.queryForList("select id from identity_account where id = ? for update", docente.id()),
				List.of(() -> statusOf(deactivation(admin, docente.id(), PASSWORD, docente.email())),
						() -> statusOf(http.post().uri("/api/v1/auth/password/reset/confirm")
								.contentType(MediaType.APPLICATION_JSON)
								.body(Map.of("token", token, "newPassword", "otra clave de prueba")).exchange())));

		assertThat(results).containsExactly(204, 400);
	}

	private RestTestClient.ResponseSpec verification(String challenge, String code) {
		return http.post().uri("/api/v1/auth/2fa/verify").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("challengeId", challenge, "code", code)).exchange();
	}

	private int sessionsOf(UUID account) {
		return jdbc.queryForObject("select count(*) from identity_session where account_id = ?", Integer.class, account);
	}

	private String challenge(TestOrganization organization, TestUser user) {
		Map<String, Object> body = organization.login(user.email(), PASSWORD).expectStatus().isAccepted()
				.expectBody(new ParameterizedTypeReference<Map<String, Object>>() { }).returnResult().getResponseBody();
		return (String) body.get("challengeId");
	}

	private static RestTestClient.ResponseSpec suspension(RestTestClient client, HttpMethod method, UUID account) {
		return client.method(method).uri("/api/v1/accounts/{id}/suspension", account).exchange();
	}

	private static RestTestClient.ResponseSpec deactivation(RestTestClient client, UUID account, String password,
			String email) {
		return deactivation(client, account, password, email, null, null);
	}

	private static RestTestClient.ResponseSpec deactivation(RestTestClient client, UUID account, String password,
			String email, String challenge, String code) {
		Map<String, Object> body = new HashMap<>();
		body.put("currentPassword", password);
		body.put("email", email);
		body.put("challengeId", challenge);
		body.put("code", code);
		return client.post().uri("/api/v1/accounts/{id}/deactivation", account).contentType(MediaType.APPLICATION_JSON)
				.body(body).exchange();
	}

	private RestTestClient.ResponseSpec me(TestSession session) {
		return http.get().uri("/api/v1/auth/me").cookie(TestSession.ACCESS_COOKIE, session.accessToken()).exchange();
	}

	private RestTestClient.ResponseSpec refresh(TestSession session) {
		return http.post().uri("/api/v1/auth/refresh").cookie(TestSession.REFRESH_COOKIE, session.refreshToken())
				.exchange();
	}

	private static int statusOf(RestTestClient.ResponseSpec response) {
		return response.returnResult(Void.class).getStatus().value();
	}

	private static void expectType(RestTestClient.ResponseSpec response, int status, String type) {
		response.expectStatus().isEqualTo(status).expectBody().jsonPath("$.type").isEqualTo(PROBLEM + type);
	}

	private String status(UUID account) {
		return jdbc.queryForObject("select status from identity_account where id = ?", String.class, account);
	}

	private List<String> statuses(TestOrganization organization) {
		return jdbc.queryForList("select status from identity_account where organization_id = ?", String.class,
				organization.id());
	}

	/** Toma filas, larga los pedidos de a uno esperando que cada uno quede frenado, y confirma. */
	private <T> List<T> whileHolding(Runnable take, List<Supplier<T>> requests) throws Exception {
		ExecutorService threads = Executors.newFixedThreadPool(requests.size() + 1);
		CountDownLatch taken = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		try {
			Future<?> holder = threads.submit(() -> transaction.executeWithoutResult(tx -> {
				take.run();
				taken.countDown();
				try {
					release.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(taken.await(10, TimeUnit.SECONDS)).isTrue();
			List<Future<T>> responses = new ArrayList<>();
			for (Supplier<T> request : requests) {
				responses.add(threads.submit(request::get));
				// Sin fallar acá si no se frena: lo que dice si estuvo bien es el resultado.
				for (int i = 0; i < 200 && waiting() < responses.size() && !responses.getLast().isDone(); i++) {
					Thread.sleep(25);
				}
			}
			release.countDown();
			holder.get(10, TimeUnit.SECONDS);
			List<T> results = new ArrayList<>();
			for (Future<T> response : responses) {
				results.add(response.get(20, TimeUnit.SECONDS));
			}
			return results;
		} finally {
			release.countDown();
			threads.shutdownNow();
		}
	}

	private int waiting() {
		return jdbc.queryForObject("select count(*) from pg_stat_activity where datname = current_database()"
				+ " and wait_event_type = 'Lock' and query ilike '%identity%'", Integer.class);
	}
}
