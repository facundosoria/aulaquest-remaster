package com.aulaquest.notifications;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.spi.AccountDirectory;
import com.aulaquest.identity.spi.event.TermsPublished;
import com.aulaquest.notifications.application.TermsNotices;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** El aviso en la campana al publicar términos: criterio 19. */
@IntegrationTest
class AvisoDeTerminosIT {

	/** Más de dos tandas. */
	private static final int EXTRA = 1_050;

	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;
	private final TermsNotices notices;
	private final AccountDirectory directory;

	@Autowired
	AvisoDeTerminosIT(TestOrganizations organizations, JdbcTemplate jdbc, TermsNotices notices,
			AccountDirectory directory) {
		this.organizations = organizations;
		this.jdbc = jdbc;
		this.notices = notices;
		this.directory = directory;
	}

	@Test
	void cada_cuenta_activada_recibe_uno_menos_quien_publico_y_el_evento_repetido_no_da_dos() {
		TestOrganization escuela = organizations.create();
		TestOrganization otra = organizations.create();
		UUID publisher = escuela.user(Role.ADMIN).id();
		loadAccounts(escuela);
		// Una de cada estado que no puede entrar o no terminó de activarse.
		UUID suspended = escuela.user(Role.GESTOR).id();
		UUID pending = escuela.user(Role.PROFESSOR).id();
		UUID waitingCourse = escuela.user(Role.STUDENT).id();
		jdbc.update("update identity_account set status = 'SUSPENDED' where id = ?", suspended);
		jdbc.update("update identity_account set status = 'PENDING_EMAIL' where id = ?", pending);
		jdbc.update("update identity_account set status = 'PENDING_COURSE' where id = ?", waitingCourse);
		UUID gone = jdbc.queryForObject("select id from identity_account where organization_id = ? and email = ?",
				UUID.class, escuela.id(), "carga1@" + escuela.slug() + ".test");
		jdbc.update("update identity_account set status = 'DEACTIVATED', deactivated_at = now() where id = ?", gone);

		publish(escuela.as(Role.ADMIN));

		// Las cargadas menos la dada de baja, y el alumno sin curso.
		assertThat(recipients(escuela)).hasSize(EXTRA).doesNotHaveDuplicates().contains(waitingCourse)
				.doesNotContain(publisher, suspended, pending, gone);
		assertThat(recipients(otra)).isEmpty();
		assertThat(jdbc.queryForMap("select distinct title, link from notifications_notification where "
				+ "organization_id = ? and kind = 'TERMS_PUBLISHED'", escuela.id()))
				.containsEntry("title", "Hay términos nuevos para aceptar").containsEntry("link", "/terms");

		TermsPublished again = new TermsPublished(escuela.id(), 1, Instant.now(), publisher, Instant.now());
		assertThat((int) TenantScope.call(escuela.id(), () -> notices.termsPublished(again))).isZero();
		assertThat(recipients(escuela)).hasSize(EXTRA);
	}

	@Test
	void las_cuentas_se_piden_de_a_500_como_mucho() {
		TestOrganization escuela = organizations.create();

		for (int limit : new int[] { 0, AccountDirectory.MAX_IDS + 1 }) {
			assertThatThrownBy(() -> TenantScope.call(escuela.id(), () -> directory.activatedIds(null, limit)))
					.isInstanceOf(IllegalArgumentException.class);
		}
		assertThatThrownBy(() -> directory.activatedIds(null, 1)).isInstanceOf(IllegalStateException.class);
	}

	/** Cuentas activas copiadas de la del docente: invitar de a una tardaría demasiado. */
	private void loadAccounts(TestOrganization escuela) {
		jdbc.update("insert into identity_account select (jsonb_populate_record(a, jsonb_build_object("
				+ "'id', gen_random_uuid(), 'email', 'carga' || n || '@' || ? || '.test', 'status', 'ACTIVE'))).* "
				+ "from identity_account a, generate_series(1, " + EXTRA + ") n where a.id = ?", escuela.slug(),
				escuela.user(Role.PROFESSOR).id());
	}

	private static void publish(RestTestClient admin) {
		Map<?, ?> draft = admin.put().uri("/api/v1/terms/draft").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("content", "Texto de prueba")).exchange().expectStatus().isOk()
				.expectBody(Map.class).returnResult().getResponseBody();
		admin.post().uri("/api/v1/terms/versions").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("draftId", draft.get("id"), "draftRevision", draft.get("revision"), "accept", true))
				.exchange().expectStatus().isCreated();
	}

	private List<UUID> recipients(TestOrganization organization) {
		return jdbc.queryForList("select recipient_id from notifications_notification where organization_id = ? "
				+ "and kind = 'TERMS_PUBLISHED'", UUID.class, organization.id());
	}
}
