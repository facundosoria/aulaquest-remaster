package com.aulaquest.identity;

import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.aulaquest.administration.spi.Parameters;
import com.aulaquest.identity.application.AttemptGuard;
import com.aulaquest.identity.application.FirstAdminService;
import com.aulaquest.identity.application.IdentitySettings;
import com.aulaquest.identity.application.InvitationService;
import com.aulaquest.identity.application.TermsPublishingService;
import com.aulaquest.identity.application.TermsSettings;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.domain.port.AccountChanges;
import com.aulaquest.identity.domain.port.Accounts;
import com.aulaquest.identity.domain.port.OneTimeTokens;
import com.aulaquest.identity.domain.port.Organizations;
import com.aulaquest.identity.domain.port.PasswordHasher;
import com.aulaquest.identity.domain.port.RowLocks;
import com.aulaquest.identity.domain.port.TermsAcceptances;
import com.aulaquest.identity.domain.port.TermsVersions;
import com.aulaquest.identity.spi.StudentInvitations;
import com.aulaquest.platform.spi.mail.MailSender;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.SentMails;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.identity.PublicarTerminosIT.body;
import static com.aulaquest.identity.PublicarTerminosIT.publish;
import static com.aulaquest.identity.PublicarTerminosIT.save;
import static org.assertj.core.api.Assertions.assertThat;

/** Activar la cuenta con términos publicados: criterios 1 (activar), 6, 7, 8 y 16 (activar). */
@IntegrationTest
class ActivarConTerminosIT {

	private static final String PASSWORD = "una clave nueva y larga";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final SentMails mails;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	ActivarConTerminosIT(RestTestClient http, TestOrganizations organizations, SentMails mails, JdbcTemplate jdbc,
			PlatformTransactionManager transactions) {
		this.http = http;
		this.organizations = organizations;
		this.mails = mails;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Test
	void sin_texto_publicado_se_activa_como_siempre_aunque_haya_un_borrador() {
		TestOrganization escuela = organizations.create();
		save(escuela.as(Role.ADMIN), null, null, "Texto de prueba en borrador", null).expectStatus().isOk();
		// Lo de otra organización no le pide nada a esta.
		publishText(organizations.create().as(Role.ADMIN), "Texto de prueba de otra", null);
		String email = invite(escuela, "sin-texto");

		activate(mails.lastTokenTo(email), 7).expectStatus().isNoContent();

		assertThat(status(escuela, email)).isEqualTo("ACTIVE");
		assertThat(acceptances(escuela, email)).isEmpty();
	}

	@Test
	void sin_el_numero_o_con_uno_viejo_la_cuenta_sigue_pendiente_y_el_mismo_enlace_sirve_despues() {
		TestOrganization escuela = organizations.create();
		publishText(escuela.as(Role.ADMIN), "Texto de prueba uno", null);
		publishText(escuela.as(Role.ADMIN), "Texto de prueba dos", "Cambia el dos");
		String email = invite(escuela, "nueva");
		String token = mails.lastTokenTo(email);

		for (Integer number : new Integer[] { null, 1, 3 }) {
			assertThat(body(activate(token, number).expectStatus().isEqualTo(409)))
					.containsEntry("type", "urn:aulaquest:problem:terms-outdated").containsEntry("currentVersion", 2);
		}
		assertThat(status(escuela, email)).isEqualTo("PENDING_EMAIL");
		assertThat(acceptances(escuela, email)).isEmpty();

		activate(token, 2).expectStatus().isNoContent();

		assertThat(status(escuela, email)).isEqualTo("ACTIVE");
		assertThat(acceptances(escuela, email)).containsExactly("2 ACTIVATION");
		http.post().uri("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("organization", escuela.slug(), "email", email, "password", PASSWORD)).exchange()
				.expectStatus().isOk();
	}

	@Test
	void un_enlace_que_no_sirve_contesta_lo_mismo_se_mande_o_no_el_numero() {
		TestOrganization escuela = organizations.create();
		publishText(escuela.as(Role.ADMIN), "Texto de prueba", null);
		String used = mails.lastTokenTo(invite(escuela, "usado"));
		activate(used, 1).expectStatus().isNoContent();
		String email = invite(escuela, "vencido");
		String expired = mails.lastTokenTo(email);
		jdbc.update("update identity_one_time_token set expires_at = now() - interval '1 minute' where account_id = "
				+ "(select id from identity_account where email = ?)", email);

		for (String token : List.of("inventado", used, expired)) {
			for (Integer number : new Integer[] { null, 1, 9 }) {
				assertThat(body(activate(token, number).expectStatus().isBadRequest()))
						.containsEntry("detail", "El enlace ya se usó o venció. Pedí uno nuevo.")
						.doesNotContainKey("currentVersion");
			}
		}
	}

	@Test
	void el_primer_administrador_y_el_alumno_de_la_lista_pasan_por_la_misma_regla(
			@Autowired FirstAdminService firstAdmins, @Autowired TermsPublishingService publishing,
			@Autowired StudentInvitations students) {
		String slug = "terminos-" + UUID.randomUUID().toString().substring(0, 8);
		String email = "primera@" + slug + ".test";
		firstAdmins.create(slug, "Escuela " + slug, email, "Persona", "Primera");
		String token = mails.lastTokenTo(email);
		UUID organization = jdbc.queryForObject("select id from identity_organization where slug = ?", UUID.class, slug);
		UUID account = jdbc.queryForObject("select id from identity_account where email = ?", UUID.class, email);
		AuthenticatedUser admin = new AuthenticatedUser(account, organization, UUID.randomUUID(), "ADMIN",
				Set.of(), false);
		// Una organización sin administrador activo no publica por la API: el texto se deja publicado directo.
		TenantScope.run(organization, () -> {
			var draft = publishing.save(admin, null, null, "Texto de prueba", null);
			publishing.publish(admin, draft.id(), draft.revision(), null, true);
		});
		jdbc.update("delete from identity_terms_acceptance where account_id = ?", account);

		activate(token, null).expectStatus().isEqualTo(409);
		activate(token, 1).expectStatus().isNoContent();

		TestOrganization escuela = organizations.create();
		publishText(escuela.as(Role.ADMIN), "Texto de prueba", null);
		String student = "alumno." + escuela.slug() + "@example.com";
		TenantScope.run(escuela.id(), () -> transaction.executeWithoutResult(tx -> students.invite(student, "Ana", "Paz")));

		activate(mails.lastTokenTo(student), null).expectStatus().isEqualTo(409);
		activate(mails.lastTokenTo(student), 1).expectStatus().isNoContent();
		assertThat(acceptances(escuela, student)).containsExactly("1 ACTIVATION");
	}

	/** El servicio se arma a mano con la llave apagada: otra configuración sería otro arranque de Spring. */
	@Test
	void con_la_exigencia_apagada_se_activa_sin_aceptar_y_la_vigente_se_guarda_igual(
			@Autowired Organizations organizationRows, @Autowired Accounts accounts, @Autowired AccountChanges changes,
			@Autowired OneTimeTokens tokens, @Autowired Parameters parameters, @Autowired RowLocks locks,
			@Autowired PasswordHasher passwordHasher, @Autowired AttemptGuard attempts, @Autowired MailSender mail,
			@Autowired IdentitySettings settings, @Autowired TermsVersions versions,
			@Autowired TermsAcceptances acceptanceRows, @Autowired Clock clock,
			@Autowired PlatformTransactionManager transactions) {
		TestOrganization escuela = organizations.create();
		publishText(escuela.as(Role.ADMIN), "Texto de prueba uno", null);
		publishText(escuela.as(Role.ADMIN), "Texto de prueba dos", "Cambia el dos");
		ListAppender<ILoggingEvent> log = new ListAppender<>();
		log.start();
		Logger logger = (Logger) LoggerFactory.getLogger(InvitationService.class);
		logger.addAppender(log);
		InvitationService off;
		try {
			off = new InvitationService(organizationRows, accounts, changes, tokens, parameters, locks, passwordHasher,
					attempts, mail, settings, versions, acceptanceRows, new TermsSettings(false), clock, transactions);
		} finally {
			logger.detachAppender(log);
		}
		assertThat(log.list).extracting(ILoggingEvent::getFormattedMessage)
				.anyMatch(message -> message.contains("aulaquest.identity.terms.enforced=false"));

		for (Integer number : new Integer[] { null, 1, 2 }) {
			String email = invite(escuela, "apagada" + number);
			off.activate(mails.lastTokenTo(email), PASSWORD, number);

			assertThat(status(escuela, email)).isEqualTo("ACTIVE");
			assertThat(acceptances(escuela, email)).isEqualTo(number != null && number == 2
					? List.of("2 ACTIVATION") : List.of());
		}
		// Prendida, rige de nuevo.
		activate(mails.lastTokenTo(invite(escuela, "prendida")), null).expectStatus().isEqualTo(409);
	}

	private String invite(TestOrganization organization, String name) {
		String email = name + "@" + organization.slug() + ".test";
		organization.as(Role.ADMIN).post().uri("/api/v1/accounts/invitations").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("email", email, "firstNames", "Persona", "lastNames", "Invitada", "role", "PROFESSOR"))
				.exchange().expectStatus().isCreated();
		return email;
	}

	private RestTestClient.ResponseSpec activate(String token, Integer termsVersion) {
		Map<String, Object> request = new HashMap<>(Map.of("token", token, "password", PASSWORD));
		if (termsVersion != null) {
			request.put("termsVersion", termsVersion);
		}
		return http.post().uri("/api/v1/auth/activation").contentType(MediaType.APPLICATION_JSON).body(request)
				.exchange();
	}

	private String status(TestOrganization organization, String email) {
		return jdbc.queryForObject("select status from identity_account where organization_id = ? and email = ?",
				String.class, organization.id(), email);
	}

	private List<String> acceptances(TestOrganization organization, String email) {
		return jdbc.queryForList("select t.number || ' ' || t.step from identity_terms_acceptance t join "
				+ "identity_account a on a.id = t.account_id where a.organization_id = ? and a.email = ?",
				String.class, organization.id(), email);
	}

	private static void publishText(RestTestClient admin, String content, String summary) {
		publish(admin, body(save(admin, null, null, content, summary).expectStatus().isOk()), null)
				.expectStatus().isCreated();
	}
}
