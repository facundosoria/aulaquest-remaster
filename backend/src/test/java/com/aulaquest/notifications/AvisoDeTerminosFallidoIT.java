package com.aulaquest.notifications;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/** Una tanda del aviso de términos que falla ({@code PLAN.md} §11 n.º 847). */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class AvisoDeTerminosFallidoIT {

	private static final String MENSAJE = "mensaje-que-no-va-al-log";

	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;

	@Autowired
	AvisoDeTerminosFallidoIT(TestOrganizations organizations, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.jdbc = jdbc;
	}

	@Test
	void si_falla_una_tanda_publicar_no_falla_quedan_las_anteriores_y_el_log_no_lleva_el_mensaje(
			CapturedOutput output) {
		TestOrganization escuela = organizations.create();
		UUID publisher = escuela.user(Role.ADMIN).id();
		jdbc.update("insert into identity_account select (jsonb_populate_record(a, jsonb_build_object("
				+ "'id', gen_random_uuid(), 'email', 'carga' || n || '@' || ? || '.test', 'status', 'ACTIVE'))).* "
				+ "from identity_account a, generate_series(1, 700) n where a.id = ?", escuela.slug(),
				escuela.user(Role.PROFESSOR).id());
		// El orden de las tandas es el del id: la cuenta número 601 cae en la segunda.
		List<UUID> ordered = jdbc.queryForList("select id from identity_account where organization_id = ? order by id",
				UUID.class, escuela.id());
		UUID broken = ordered.get(600).equals(publisher) ? ordered.get(601) : ordered.get(600);
		// Solo falla para esa cuenta: los demás tests, que corren a la vez, no lo notan.
		String name = "falla_aviso_" + broken.toString().replace('-', '_');
		jdbc.execute("create function " + name + "() returns trigger language plpgsql as $$ begin raise exception '"
				+ MENSAJE + "'; end $$");
		try {
			jdbc.execute("create trigger " + name + " before insert on notifications_notification for each row "
					+ "when (new.recipient_id = '" + broken + "') execute function " + name + "()");

			publish(escuela.as(Role.ADMIN));
		} finally {
			jdbc.execute("drop function " + name + "() cascade");
		}

		List<UUID> firstBatch = new ArrayList<>(ordered.subList(0, 500));
		firstBatch.remove(publisher);
		assertThat(jdbc.queryForList("select recipient_id from notifications_notification where organization_id = ? "
				+ "and kind = 'TERMS_PUBLISHED'", UUID.class, escuela.id()))
				.containsExactlyInAnyOrderElementsOf(firstBatch);
		// La línea del oyente dice la clase del error y no su mensaje.
		assertThat(output.getAll().lines().filter(line -> line.contains("notifications no pudo avisar")
				&& line.contains(escuela.id().toString()))).singleElement().asString()
				.contains("TermsPublished version=1", "PSQLException").doesNotContain(MENSAJE);
		// Nadie más lo repite ni deja la traza. Queda afuera el aviso propio de Hibernate, que copia todo error de la
		// base y no depende del oyente.
		assertThat(output.getAll().lines().filter(line -> !line.contains(" org.hibernate.orm.jdbc.error ")))
				.noneMatch(line -> line.contains(MENSAJE)
						|| line.contains("at com.aulaquest.notifications.application.TermsNotices"));
	}

	private static void publish(RestTestClient admin) {
		Map<?, ?> draft = admin.put().uri("/api/v1/terms/draft").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("content", "Texto de prueba")).exchange().expectStatus().isOk()
				.expectBody(Map.class).returnResult().getResponseBody();
		admin.post().uri("/api/v1/terms/versions").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("draftId", draft.get("id"), "draftRevision", draft.get("revision"), "accept", true))
				.exchange().expectStatus().isCreated();
	}
}
