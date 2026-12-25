package com.aulaquest.identity;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.application.AdminRecoveryService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.infrastructure.RecoverAdminCommand;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestSession;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.identity.AceptarTerminosIT.accept;
import static com.aulaquest.identity.PublicarTerminosIT.body;
import static com.aulaquest.identity.PublicarTerminosIT.publish;
import static com.aulaquest.identity.PublicarTerminosIT.save;
import static org.assertj.core.api.Assertions.assertThat;

/** Publicar nunca deja a la institución sin quien la administre: criterios 14 y 15. */
@IntegrationTest
class NadieAfueraIT {

	private static final String PASSWORD = "una clave elegida por mi";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final AccountService accounts;
	private final AdminRecoveryService recovery;
	private final JdbcTemplate jdbc;

	@Autowired
	NadieAfueraIT(RestTestClient http, TestOrganizations organizations, AccountService accounts,
			AdminRecoveryService recovery, JdbcTemplate jdbc) {
		this.http = http;
		this.organizations = organizations;
		this.accounts = accounts;
		this.recovery = recovery;
		this.jdbc = jdbc;
	}

	@Test
	void vencido_el_plazo_quien_publico_administra_y_otro_administrador_acepta_solo() {
		TestOrganization escuela = organizations.create();
		RestTestClient publisher = escuela.as(Role.ADMIN);
		publishText(publisher, "Texto de prueba", null);
		RestTestClient other = as(escuela, otherAdmin(escuela));
		expire(escuela);

		administer(publisher).expectStatus().isOk();
		administer(other).expectStatus().isForbidden();
		accept(other, 1).expectStatus().isNoContent();
		administer(other).expectStatus().isOk();
	}

	@Test
	void el_unico_administrador_que_perdio_la_cuenta_la_recupera_y_acepta() {
		TestOrganization escuela = organizations.create();
		publishText(escuela.as(Role.ADMIN), "Texto de prueba", null);
		// Le falta aceptar y ya venció: el peor caso.
		jdbc.update("delete from identity_terms_acceptance where account_id = ?", escuela.user(Role.ADMIN).id());
		expire(escuela);
		String email = "recuperado@" + escuela.slug() + ".test";
		jdbc.update("update identity_account set email = ? where id = ?", "perdido@" + escuela.slug() + ".test",
				escuela.user(Role.ADMIN).id());

		String code = code(escuela.slug(), "perdido@" + escuela.slug() + ".test");
		http.post().uri("/api/v1/auth/admin-recovery").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("token", code, "email", email, "password", PASSWORD)).exchange()
				.expectStatus().isNoContent();
		RestTestClient admin = as(escuela, email);

		administer(admin).expectStatus().isForbidden();
		accept(admin, 1).expectStatus().isNoContent();
		administer(admin).expectStatus().isOk();
	}

	private static RestTestClient.ResponseSpec administer(RestTestClient admin) {
		return admin.get().uri("/api/v1/accounts").exchange();
	}

	private RestTestClient as(TestOrganization organization, String email) {
		TestSession session = TestOrganization.sessionIn(
				organization.login(email, PASSWORD).expectStatus().isOk().returnResult());
		return http.mutate().defaultCookie(TestSession.ACCESS_COOKIE, session.accessToken()).build();
	}

	private String otherAdmin(TestOrganization escuela) {
		String email = "segundo@" + escuela.slug() + ".test";
		UUID id = TenantScope.call(escuela.id(),
				() -> accounts.provision(email, "Segundo", "Admin", PASSWORD, Role.ADMIN, false).id());
		assertThat(id).isNotNull();
		return email;
	}

	/** El código que imprime el comando del servidor. */
	private String code(String slug, String email) {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		int exit = new RecoverAdminCommand(recovery).execute(new DefaultApplicationArguments(
				"--" + RecoverAdminCommand.PREFIX + "organization=" + slug,
				"--" + RecoverAdminCommand.PREFIX + "email=" + email),
				new PrintStream(bytes, true, StandardCharsets.UTF_8));
		String output = bytes.toString(StandardCharsets.UTF_8);
		assertThat(exit).as(output).isZero();
		Matcher code = Pattern.compile("[A-Za-z0-9_-]{40,}").matcher(output);
		assertThat(code.find()).as(output).isTrue();
		return code.group();
	}

	private void expire(TestOrganization organization) {
		jdbc.update("update identity_terms_version set published_at = now() - interval '100 days', "
				+ "required_from = now() - interval '1 day' where organization_id = ?", organization.id());
	}

	private static void publishText(RestTestClient admin, String content, String summary) {
		publish(admin, body(save(admin, null, null, content, summary).expectStatus().isOk()), null)
				.expectStatus().isCreated();
	}
}
