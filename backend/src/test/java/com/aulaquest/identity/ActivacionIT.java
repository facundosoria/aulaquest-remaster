package com.aulaquest.identity;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.identity.domain.AccountStatus;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.domain.port.Accounts;
import com.aulaquest.identity.domain.port.RowLocks;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.SentMails;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/** Activar la cuenta invitada con el enlace del correo. */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class ActivacionIT {

	private static final ParameterizedTypeReference<Map<String, Object>> MAP = new ParameterizedTypeReference<>() { };
	private static final String PROBLEM = "urn:aulaquest:problem:";
	private static final String PASSWORD = "una clave elegida por mi";
	private static final String OTHER_PASSWORD = "otra clave elegida por mi";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final SentMails mails;
	private final Accounts accounts;
	private final RowLocks locks;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	ActivacionIT(RestTestClient http, TestOrganizations organizations, SentMails mails, Accounts accounts,
			RowLocks locks, JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.http = http;
		this.organizations = organizations;
		this.mails = mails;
		this.accounts = accounts;
		this.locks = locks;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Test
	void activar_deja_entrar_sin_abrir_sesion_y_el_alumno_queda_pendiente_de_curso(CapturedOutput output) {
		TestOrganization escuela = organizations.create();

		for (Role role : Role.values()) {
			String email = emailOf(escuela, role.name().toLowerCase());
			String token = invite(escuela, email, role);
			escuela.login(email, PASSWORD).expectStatus().isUnauthorized()
					.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "invalid-credentials");

			activate(token, PASSWORD).expectStatus().isNoContent()
					.expectHeader().doesNotExist("Set-Cookie")
					.expectBody().isEmpty();

			assertThat(statusOf(escuela, email)).isEqualTo(role == Role.STUDENT ? "PENDING_COURSE" : "ACTIVE");
			assertThat(jdbc.queryForObject("""
					select t.used_at is not null from identity_one_time_token t
					join identity_account a on a.id = t.account_id where a.organization_id = ? and a.email = ?""",
					Boolean.class, escuela.id(), email)).isTrue();
			escuela.login(email, PASSWORD).expectStatus().isOk()
					.expectBody().jsonPath("$.account.mustChangePassword").isEqualTo(false);
			assertThat(output.getAll()).doesNotContain(token, PASSWORD);
		}
	}

	@Test
	void un_enlace_que_no_sirve_responde_siempre_lo_mismo() {
		TestOrganization escuela = organizations.create();

		String used = invite(escuela, emailOf(escuela, "usado"), Role.PROFESSOR);
		activate(used, PASSWORD).expectStatus().isNoContent();

		String expired = invite(escuela, emailOf(escuela, "vencido"), Role.PROFESSOR);
		jdbc.update("update identity_one_time_token set expires_at = now() - interval '1 second' where account_id = ?",
				idOf(escuela, emailOf(escuela, "vencido")));

		String cancelled = invite(escuela, emailOf(escuela, "anulado"), Role.PROFESSOR);
		jdbc.update("update identity_account set status = 'DEACTIVATED', deactivated_at = now() where id = ?",
				idOf(escuela, emailOf(escuela, "anulado")));

		// Un enlace de clave de una cuenta que después quedó pendiente: solo lo frena el propósito.
		String alumno = escuela.user(Role.STUDENT).email();
		http.post().uri("/api/v1/auth/password/reset").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("organization", escuela.slug(), "email", alumno)).exchange().expectStatus().isNoContent();
		String reset = mails.lastTokenTo(alumno);
		jdbc.update("update identity_account set status = 'PENDING_EMAIL' where id = ?", escuela.user(Role.STUDENT).id());

		TestOrganization suspendida = organizations.create();
		String suspended = invite(suspendida, emailOf(suspendida, "suspendida"), Role.PROFESSOR);
		jdbc.update("update identity_organization set status = 'SUSPENDED' where id = ?", suspendida.id());

		Map<String, Object> invented = rejected("un-token-inventado");
		assertThat(invented).containsEntry("type", PROBLEM + "invalid-link");
		for (String token : List.of(used, expired, cancelled, reset, suspended)) {
			assertThat(rejected(token)).isEqualTo(invented);
		}

		// Suspendida la organización no se gastó nada: al volver, el mismo enlace sirve.
		jdbc.update("update identity_organization set status = 'ACTIVE' where id = ?", suspendida.id());
		activate(suspended, PASSWORD).expectStatus().isNoContent();
	}

	@Test
	void una_clave_o_un_dominio_que_no_sirven_no_gastan_el_enlace() {
		TestOrganization escuela = organizations.create();
		String email = emailOf(escuela, "con.calma");
		String token = invite(escuela, email, Role.GESTOR);

		for (String password : List.of("corta", "123456789012", "a".repeat(73), " ".repeat(20))) {
			expectInvalid(activate(token, password));
		}
		expectInvalid(activate("x".repeat(101), PASSWORD));

		allowDomains(escuela, "otra.test");
		expectInvalid(activate(token, PASSWORD));
		assertThat(statusOf(escuela, email)).isEqualTo("PENDING_EMAIL");
		// Con un enlace que no sirve no se dice nada del dominio.
		assertThat(rejected("un-token-inventado")).containsEntry("type", PROBLEM + "invalid-link");

		allowDomains(escuela, escuela.slug() + ".test");
		activate(token, "a".repeat(72)).expectStatus().isNoContent();
		escuela.login(email, "a".repeat(72)).expectStatus().isOk();
	}

	/** La clave se revisa antes de mirar el enlace: la respuesta no depende de cuál se presentó. */
	@Test
	void con_un_enlace_inventado_la_clave_que_no_sirve_se_rechaza_igual() {
		expectInvalid(activate("un-token-inventado", "corta"));
	}

	/** El dominio de una invitación solo se le dice a quien tiene un enlace vivo de ella. */
	@Test
	void con_un_enlace_usado_o_anulado_no_se_dice_nada_del_dominio() {
		TestOrganization escuela = organizations.create();
		String used = invite(escuela, emailOf(escuela, "usado"), Role.PROFESSOR);
		activate(used, PASSWORD).expectStatus().isNoContent();
		String cancelled = invite(escuela, emailOf(escuela, "anulado"), Role.PROFESSOR);
		jdbc.update("update identity_account set status = 'DEACTIVATED', deactivated_at = now() where id = ?",
				idOf(escuela, emailOf(escuela, "anulado")));
		allowDomains(escuela, "otra.test");

		for (String token : List.of(used, cancelled)) {
			assertThat(rejected(token)).containsEntry("type", PROBLEM + "invalid-link");
		}
	}

	/** Los dos pasan la consulta sin bloqueo; el segundo, al tener la cuenta, ve lo que dejó el primero. */
	@Test
	void el_mismo_enlace_dos_veces_a_la_vez_activa_una_sola() throws Exception {
		TestOrganization escuela = organizations.create();
		String email = emailOf(escuela, "doble");
		String token = invite(escuela, email, Role.PROFESSOR);
		UUID account = idOf(escuela, email);

		ExecutorService threads = Executors.newFixedThreadPool(3);
		CountDownLatch release = new CountDownLatch(1);
		try {
			Future<?> holder = hold(threads, "identity_account", "id", account, release);
			Future<Integer> first = threads.submit(() -> status(activate(token, PASSWORD)));
			Future<Integer> second = threads.submit(() -> status(activate(token, OTHER_PASSWORD)));
			awaitWaiting("identity_account", 2);
			release.countDown();
			holder.get(10, TimeUnit.SECONDS);

			int one = first.get(20, TimeUnit.SECONDS);
			int other = second.get(20, TimeUnit.SECONDS);
			assertThat(List.of(one, other)).containsExactlyInAnyOrder(204, 400);
			escuela.login(email, one == 204 ? PASSWORD : OTHER_PASSWORD).expectStatus().isOk();
			escuela.login(email, one == 204 ? OTHER_PASSWORD : PASSWORD).expectStatus().isUnauthorized();
		} finally {
			release.countDown();
			threads.shutdownNow();
		}
	}

	/**
	 * La hora se toma con las dos filas tomadas. Con la cuenta tomada por otro, además, el enlace sigue libre: el
	 * orden es la cuenta y después el token.
	 */
	@ParameterizedTest
	@ValueSource(strings = {"identity_account", "identity_one_time_token"})
	void un_enlace_que_vence_mientras_espera_la_fila_no_sirve(String table) throws Exception {
		TestOrganization escuela = organizations.create();
		String email = emailOf(escuela, "justo");
		String token = invite(escuela, email, Role.PROFESSOR);
		UUID account = idOf(escuela, email);
		Instant expires = Instant.now().plusSeconds(3).truncatedTo(ChronoUnit.MICROS);
		jdbc.update("update identity_one_time_token set expires_at = ? where account_id = ?", Timestamp.from(expires),
				account);

		ExecutorService threads = Executors.newFixedThreadPool(2);
		CountDownLatch release = new CountDownLatch(1);
		try {
			boolean accountHeld = table.equals("identity_account");
			Future<?> holder = hold(threads, table, accountHeld ? "id" : "account_id", account, release);
			Future<EntityExchangeResult<Map<String, Object>>> response = threads.submit(
					(Callable<EntityExchangeResult<Map<String, Object>>>) () -> activate(token, PASSWORD)
							.expectBody(MAP).returnResult());
			awaitWaiting(table, 1);
			assertThat(Instant.now()).as("el pedido espera la fila antes de que venza").isBefore(expires);
			if (accountHeld) {
				jdbc.queryForList("select id from identity_one_time_token where account_id = ? for update nowait",
						account);
			}
			Thread.sleep(Duration.between(Instant.now(), expires).toMillis() + 200);
			release.countDown();
			holder.get(10, TimeUnit.SECONDS);

			assertThat(response.get(20, TimeUnit.SECONDS).getResponseBody())
					.containsEntry("type", PROBLEM + "invalid-link");
			assertThat(statusOf(escuela, email)).isEqualTo("PENDING_EMAIL");
		} finally {
			release.countDown();
			threads.shutdownNow();
		}
	}

	@Test
	void el_bloqueo_de_la_cuenta_relee_una_entity_ya_cargada() {
		TestOrganization escuela = organizations.create();
		UUID account = escuela.user(Role.PROFESSOR).id();

		TenantScope.run(escuela.id(), () -> transaction.executeWithoutResult(tx -> {
			assertThat(accounts.findById(account).orElseThrow().status()).isEqualTo(AccountStatus.ACTIVE);
			// Otra transacción la cambia y confirma, en otro hilo para que use su propia conexión.
			try (ExecutorService other = Executors.newSingleThreadExecutor()) {
				other.submit(() -> jdbc.update(
						"update identity_account set status = 'SUSPENDED', version = version + 1 where id = ?", account));
			}
			assertThat(locks.lockAccount(account).orElseThrow().status()).isEqualTo(AccountStatus.SUSPENDED);
		}));
		// La de otra organización no se ve.
		TenantScope.run(organizations.create().id(), () -> transaction.executeWithoutResult(
				tx -> assertThat(locks.lockAccount(account)).isEmpty()));
	}

	/** Toma la fila en una transacción propia hasta que se suelte. */
	private Future<?> hold(ExecutorService threads, String table, String column, UUID value, CountDownLatch release)
			throws InterruptedException {
		CountDownLatch taken = new CountDownLatch(1);
		Future<?> holder = threads.submit(() -> transaction.executeWithoutResult(tx -> {
			jdbc.queryForList("select id from " + table + " where " + column + " = ? for update", value);
			taken.countDown();
			try {
				release.await(20, TimeUnit.SECONDS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}));
		assertThat(taken.await(10, TimeUnit.SECONDS)).isTrue();
		return holder;
	}

	private void awaitWaiting(String table, int requests) throws InterruptedException {
		for (int i = 0; i < 200 && waiting(table) < requests; i++) {
			Thread.sleep(25);
		}
		assertThat(waiting(table)).as("pedidos esperando la fila de " + table).isEqualTo(requests);
	}

	private int waiting(String table) {
		return jdbc.queryForObject("select count(*) from pg_stat_activity where datname = current_database()"
				+ " and wait_event_type = 'Lock' and query ilike ?", Integer.class, "%" + table + "%");
	}

	/** Invita y devuelve el token del correo. */
	private String invite(TestOrganization organization, String email, Role role) {
		organization.as(Role.ADMIN).post().uri("/api/v1/accounts/invitations")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("email", email, "firstNames", "Persona", "lastNames", "Invitada", "role", role.name()))
				.exchange().expectStatus().isCreated();
		return mails.lastTokenTo(email);
	}

	private RestTestClient.ResponseSpec activate(String token, String password) {
		return http.post().uri("/api/v1/auth/activation")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("token", token, "password", password))
				.exchange();
	}

	private Map<String, Object> rejected(String token) {
		return activate(token, OTHER_PASSWORD).expectStatus().isBadRequest().expectBody(MAP).returnResult()
				.getResponseBody();
	}

	private void allowDomains(TestOrganization organization, String domain) {
		organization.as(Role.ADMIN).put().uri("/api/v1/administration/parameters/PAR-26")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("value", List.of(domain)))
				.exchange().expectStatus().isOk();
	}

	private static int status(RestTestClient.ResponseSpec response) {
		return response.returnResult(Void.class).getStatus().value();
	}

	private static void expectInvalid(RestTestClient.ResponseSpec response) {
		response.expectStatus().isBadRequest().expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "validation-error");
	}

	private static String emailOf(TestOrganization organization, String name) {
		return name + "@" + organization.slug() + ".test";
	}

	private UUID idOf(TestOrganization organization, String email) {
		return jdbc.queryForObject("select id from identity_account where organization_id = ? and email = ?", UUID.class,
				organization.id(), email);
	}

	private String statusOf(TestOrganization organization, String email) {
		return jdbc.queryForObject("select status from identity_account where organization_id = ? and email = ?",
				String.class, organization.id(), email);
	}
}
