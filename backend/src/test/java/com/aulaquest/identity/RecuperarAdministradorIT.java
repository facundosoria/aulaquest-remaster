package com.aulaquest.identity;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.application.AdminRecoveryService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.domain.SecretToken;
import com.aulaquest.identity.infrastructure.RecoverAdminCommand;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.SentMails;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestSession;
import com.aulaquest.testsupport.TestUser;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/** El comando del administrador que perdió su correo, y el código que emite. */
@IntegrationTest
class RecuperarAdministradorIT {

	private static final String PASSWORD = "una clave elegida por mi";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final AccountService accounts;
	private final AdminRecoveryService recovery;
	private final SentMails mails;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	private final ApplicationContext context;

	@Autowired
	RecuperarAdministradorIT(RestTestClient http, TestOrganizations organizations, AccountService accounts,
			AdminRecoveryService recovery, SentMails mails, JdbcTemplate jdbc, PlatformTransactionManager transactions,
			ApplicationContext context) {
		this.http = http;
		this.organizations = organizations;
		this.accounts = accounts;
		this.recovery = recovery;
		this.mails = mails;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
		this.context = context;
	}

	@Test
	void el_codigo_solo_sale_por_la_salida_y_cambia_correo_y_clave_una_sola_vez() {
		TestOrganization escuela = organizations.create();
		TestSession session = escuela.signIn(Role.ADMIN);
		TestUser admin = uniqueEmail(escuela, escuela.user(Role.ADMIN));
		String other = otherAdmin(escuela);

		ListAppender<ILoggingEvent> log = new ListAppender<>();
		log.start();
		Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
		Logger own = (Logger) LoggerFactory.getLogger("com.aulaquest");
		Level level = own.getLevel();
		root.addAppender(log);
		own.setLevel(Level.ALL);
		Run run;
		String code;
		String newEmail = "nuevo@" + escuela.slug() + ".test";
		try {
			run = command(escuela.slug(), admin.email().toUpperCase());
			code = run.code();
			expectStatus(redeem(code, newEmail, PASSWORD), 204);
		} finally {
			own.setLevel(level);
			root.detachAppender(log);
		}

		assertThat(run.exit()).isZero();
		assertThat(run.output()).contains(admin.email(), "sirve una vez", code);
		assertThat(log.list).noneMatch(event -> (event.getFormattedMessage() + event.getThrowableProxy()).contains(code));
		assertThat(jdbc.queryForMap("select token_hash, used_at is not null as used, "
				+ "extract(epoch from (expires_at - created_at))::int as seconds from identity_one_time_token "
				+ "where account_id = ? and purpose = 'ADMIN_RECOVERY'", admin.id()))
				.containsEntry("token_hash", SecretToken.hash(code)).containsEntry("used", true)
				.containsEntry("seconds", 900);
		http.get().uri("/api/v1/auth/me").cookie(TestSession.ACCESS_COOKIE, session.accessToken()).exchange()
				.expectStatus().isUnauthorized();
		escuela.login(admin.email(), admin.password()).expectStatus().isUnauthorized();
		escuela.login(newEmail, PASSWORD).expectStatus().isOk();
		assertThat(jdbc.queryForList("select action from identity_account_change where account_id = ? "
				+ "and actor_id is null order by created_at", String.class, admin.id()))
				.containsExactly("ACCESS_RECOVERY_ISSUED", "ACCESS_RECOVERY_USED");
		for (String to : List.of(newEmail, other)) {
			assertThat(mails.lastTo(to).subject()).startsWith("Se recuperó el acceso");
		}
		assertThat(mails.lastTo(admin.email()).subject()).startsWith("Se recuperó el acceso");
		assertThat(jdbc.queryForMap("select previous_value, new_value from identity_account_change "
				+ "where account_id = ? and action = 'ACCESS_RECOVERY_USED'", admin.id()))
				.containsEntry("previous_value", admin.email()).containsEntry("new_value", newEmail);

		expectStatus(redeem(code, newEmail, PASSWORD), 400);
	}

	@Test
	void un_codigo_nuevo_anula_al_anterior_y_vencido_no_sirve() {
		TestOrganization escuela = organizations.create();
		String email = escuela.user(Role.ADMIN).email();
		String first = command(escuela.slug(), email).code();
		String second = command(escuela.slug(), email).code();

		expectStatus(redeem(first, email, PASSWORD), 400);
		jdbc.update("update identity_one_time_token set expires_at = now() - interval '1 second' where account_id = ?",
				escuela.user(Role.ADMIN).id());
		expectStatus(redeem(second, email, PASSWORD), 400);
		escuela.login(email, escuela.user(Role.ADMIN).password()).expectStatus().isOk();
	}

	@Test
	void solo_un_administrador_activo_de_una_organizacion_activa_recibe_un_codigo() {
		TestOrganization escuela = organizations.create();
		TestUser admin = escuela.user(Role.ADMIN);
		List<Run> rejected = new java.util.ArrayList<>();
		rejected.add(command(escuela.slug(), escuela.user(Role.PROFESSOR).email()));
		rejected.add(command(escuela.slug(), "nadie@" + escuela.slug() + ".test"));
		rejected.add(command("no-existe-" + escuela.slug().substring(4), admin.email()));
		jdbc.update("update identity_account set status = 'SUSPENDED' where id = ?", admin.id());
		rejected.add(command(escuela.slug(), admin.email()));
		jdbc.update("update identity_account set status = 'ACTIVE' where id = ?", admin.id());
		jdbc.update("update identity_organization set status = 'SUSPENDED' where id = ?", escuela.id());
		rejected.add(command(escuela.slug(), admin.email()));

		assertThat(rejected).allSatisfy(run -> {
			assertThat(run.exit()).isOne();
			assertThat(run.output()).startsWith("No se emitió ningún código.");
		});
		assertThat(jdbc.queryForObject("select count(*) from identity_one_time_token where organization_id = ?",
				Integer.class, escuela.id())).isZero();
		assertThat(run("--" + RecoverAdminCommand.PREFIX + "organization=" + escuela.slug()).exit()).isOne();
		assertThat(context.containsBean("recoverAdminRunner")).isFalse();
	}

	@Test
	void lo_rechazado_no_gasta_el_codigo_y_de_quien_dejo_de_ser_administrador_no_sirve() {
		TestOrganization escuela = organizations.create();
		TestUser admin = escuela.user(Role.ADMIN);
		escuela.as(Role.ADMIN).put().uri("/api/v1/administration/parameters/PAR-26")
				.contentType(MediaType.APPLICATION_JSON).body(Map.of("value", List.of("aulaquest.test"))).exchange()
				.expectStatus().isOk();
		String code = command(escuela.slug(), admin.email()).code();

		expectStatus(redeem(code, escuela.user(Role.PROFESSOR).email(), PASSWORD), 409);
		expectStatus(redeem(code, "otro@otra.test", PASSWORD), 400);
		expectStatus(redeem(code, "no es un correo", PASSWORD), 400);
		expectStatus(redeem(code, "otro@aulaquest.test", "corta"), 400);
		jdbc.update("update identity_account set status = 'SUSPENDED' where id = ?", admin.id());
		expectStatus(redeem(code, "otro@aulaquest.test", PASSWORD), 400);
		jdbc.update("update identity_account set status = 'ACTIVE', role = 'GESTOR' where id = ?", admin.id());
		expectStatus(redeem(code, "otro@aulaquest.test", PASSWORD), 400);
		jdbc.update("update identity_account set role = 'ADMIN' where id = ?", admin.id());

		expectStatus(redeem(code, "otro@aulaquest.test", PASSWORD), 204);
	}

	@Test
	void un_enlace_de_otra_cosa_no_recupera_y_el_codigo_no_sirve_para_otra_cosa() {
		TestOrganization escuela = organizations.create();
		TestUser admin = escuela.user(Role.ADMIN);
		http.post().uri("/api/v1/auth/password/reset").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("organization", escuela.slug(), "email", admin.email())).exchange()
				.expectStatus().isNoContent();
		expectStatus(redeem(mails.lastTokenTo(admin.email()), admin.email(), PASSWORD), 400);
		String code = command(escuela.slug(), admin.email()).code();

		http.post().uri("/api/v1/auth/password/reset/confirm").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("token", code, "newPassword", PASSWORD)).exchange().expectStatus().isBadRequest();
	}

	@Test
	void un_codigo_que_vence_mientras_el_pedido_espera_la_cuenta_no_sirve() throws Exception {
		TestOrganization escuela = organizations.create();
		TestUser admin = escuela.user(Role.ADMIN);
		String code = recovery.issue(escuela.slug(), admin.email()).code();
		Instant expires = Instant.now().plusSeconds(2);
		jdbc.update("update identity_one_time_token set expires_at = ? where account_id = ?",
				java.sql.Timestamp.from(expires), admin.id());
		ExecutorService threads = Executors.newFixedThreadPool(2);
		CountDownLatch taken = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		try {
			Future<?> holder = threads.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList("select id from identity_account where id = ? for update", admin.id());
				taken.countDown();
				try {
					release.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(taken.await(10, TimeUnit.SECONDS)).isTrue();
			Future<Integer> response = threads.submit(() -> redeem(code, admin.email(), PASSWORD)
					.returnResult(Void.class).getStatus().value());
			while (Instant.now().isBefore(expires.plusMillis(200))) {
				Thread.sleep(50);
			}
			assertThat(response.isDone()).as("el pedido espera la cuenta").isFalse();
			release.countDown();
			holder.get(10, TimeUnit.SECONDS);

			assertThat(response.get(20, TimeUnit.SECONDS)).isEqualTo(400);
		} finally {
			release.countDown();
			threads.shutdownNow();
		}
	}

	@Test
	void recuperar_anula_los_enlaces_de_clave_y_los_desafios_que_habia() {
		TestOrganization escuela = organizations.createWithSecondFactor();
		TestUser admin = uniqueEmail(escuela, escuela.user(Role.ADMIN));
		escuela.login(admin.email(), admin.password()).expectStatus().isAccepted();
		http.post().uri("/api/v1/auth/password/reset").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("organization", escuela.slug(), "email", admin.email())).exchange()
				.expectStatus().isNoContent();
		String link = mails.lastTokenTo(admin.email());
		// El correo más largo que entra, también en la constancia.
		String longest = "a".repeat(255 - "@aulaquest.test".length()) + "@aulaquest.test";

		expectStatus(redeem(command(escuela.slug(), admin.email()).code(), longest, PASSWORD), 204);

		assertThat(jdbc.queryForObject("select count(*) from identity_login_challenge where account_id = ?",
				Integer.class, admin.id())).isZero();
		http.post().uri("/api/v1/auth/password/reset/confirm").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("token", link, "newPassword", "otra clave de prueba")).exchange()
				.expectStatus().isBadRequest();
	}

	@Test
	void si_el_aviso_no_se_puede_guardar_la_recuperacion_no_queda() {
		TestOrganization escuela = organizations.create();
		TestUser admin = uniqueEmail(escuela, escuela.user(Role.ADMIN));
		String code = command(escuela.slug(), admin.email()).code();
		jdbc.execute("create function sin_bandeja() returns trigger language plpgsql as "
				+ "$$ begin raise exception 'sin bandeja'; end $$");
		try {
			jdbc.execute("create trigger sin_bandeja before insert on platform_mail_outbox for each row "
					+ "when (new.recipient = '" + admin.email() + "') execute function sin_bandeja()");

			expectStatus(redeem(code, "nuevo@" + escuela.slug() + ".test", PASSWORD), 500);
		} finally {
			jdbc.execute("drop function sin_bandeja() cascade");
		}

		escuela.login(admin.email(), admin.password()).expectStatus().isOk();
		expectStatus(redeem(code, "nuevo@" + escuela.slug() + ".test", PASSWORD), 204);
	}

	@Test
	void un_codigo_de_antes_de_cortar_la_cuenta_o_cambiarle_el_rol_no_vuelve_a_servir() {
		TestOrganization escuela = organizations.create();
		TestUser gestor = escuela.user(Role.GESTOR);
		RestTestClient signedIn = escuela.as(Role.ADMIN);
		jdbc.update("update identity_account set role = 'ADMIN' where id = ?", gestor.id());

		String beforeSuspension = command(escuela.slug(), gestor.email()).code();
		signedIn.post().uri("/api/v1/accounts/{id}/suspension", gestor.id()).exchange().expectStatus().isNoContent();
		signedIn.delete().uri("/api/v1/accounts/{id}/suspension", gestor.id()).exchange().expectStatus().isNoContent();
		expectStatus(redeem(beforeSuspension, gestor.email(), PASSWORD), 400);

		String beforeRole = command(escuela.slug(), gestor.email()).code();
		for (String role : List.of("GESTOR", "ADMIN")) {
			signedIn.put().uri("/api/v1/accounts/{id}/role", gestor.id()).contentType(MediaType.APPLICATION_JSON)
					.body(Map.of("role", role)).exchange().expectStatus().isOk();
		}
		expectStatus(redeem(beforeRole, gestor.email(), PASSWORD), 400);
	}

	private TestUser uniqueEmail(TestOrganization escuela, TestUser user) {
		String email = "unico@" + escuela.slug() + ".test";
		jdbc.update("update identity_account set email = ? where id = ?", email, user.id());
		return new TestUser(user.id(), email, user.password());
	}

	private String otherAdmin(TestOrganization escuela) {
		String email = "segundo@" + escuela.slug() + ".test";
		UUID id = TenantScope.call(escuela.id(),
				() -> accounts.provision(email, "Segundo", "Admin", PASSWORD, Role.ADMIN, false).id());
		assertThat(id).isNotNull();
		return email;
	}

	/** @param code vacío si no se emitió: es la línea después de la que dice que sirve una vez */
	private record Run(int exit, String output) {

		String code() {
			List<String> lines = output.lines().toList();
			int before = 0;
			while (!lines.get(before).endsWith("sirve una vez:")) {
				before++;
			}
			return lines.get(before + 1);
		}
	}

	private Run command(String slug, String email) {
		return run("--" + RecoverAdminCommand.PREFIX + "organization=" + slug,
				"--" + RecoverAdminCommand.PREFIX + "email=" + email);
	}

	private Run run(String... arguments) {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		int exit = new RecoverAdminCommand(recovery).execute(new DefaultApplicationArguments(arguments),
				new PrintStream(bytes, true, StandardCharsets.UTF_8));
		return new Run(exit, bytes.toString(StandardCharsets.UTF_8));
	}

	private RestTestClient.ResponseSpec redeem(String code, String email, String password) {
		return http.post().uri("/api/v1/auth/admin-recovery").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("token", code, "email", email, "password", password)).exchange();
	}

	private static void expectStatus(RestTestClient.ResponseSpec response, int status) {
		response.expectStatus().isEqualTo(status);
	}
}
