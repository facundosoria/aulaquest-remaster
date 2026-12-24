package com.aulaquest.identity;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.aulaquest.identity.application.TermsDraftView;
import com.aulaquest.identity.application.TermsPublishingService;
import com.aulaquest.identity.application.TermsVersionView;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.spi.event.TermsPublished;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.identity.PublicarTerminosIT.VERSIONS;
import static com.aulaquest.identity.PublicarTerminosIT.body;
import static com.aulaquest.identity.PublicarTerminosIT.publish;
import static com.aulaquest.identity.PublicarTerminosIT.save;
import static org.assertj.core.api.Assertions.assertThat;

/** Leer los términos publicados: criterio 1 (leer) y criterio 5. */
@IntegrationTest
@RecordApplicationEvents
class TerminosIT {

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;
	private final TermsPublishingService publishing;

	@Autowired
	TerminosIT(RestTestClient http, TestOrganizations organizations, JdbcTemplate jdbc,
			TermsPublishingService publishing) {
		this.publishing = publishing;
		this.http = http;
		this.organizations = organizations;
		this.jdbc = jdbc;
	}

	@Test
	void sin_texto_publicado_la_version_es_nula_y_el_borrador_no_se_ve() {
		TestOrganization escuela = organizations.create();
		save(escuela.as(Role.ADMIN), null, null, "Texto de prueba en borrador", null).expectStatus().isOk();

		read(escuela.slug()).expectStatus().isOk().expectBody()
				.json("{\"version\":null}", JsonCompareMode.STRICT);
		http.get().uri("/api/v1/auth/terms/1?organization={slug}", escuela.slug()).exchange()
				.expectStatus().isNotFound();
		// Una organización que no existe o está suspendida.
		read("no-existe").expectStatus().isNotFound();
		jdbc.update("update identity_organization set status = 'SUSPENDED' where id = ?", escuela.id());
		read(escuela.slug()).expectStatus().isNotFound();
	}

	@Test
	void la_vigente_es_la_ultima_las_anteriores_se_siguen_leyendo_y_no_se_cambian() {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);
		publishText(admin, "Texto de prueba uno", null);
		publishText(admin, "Texto de prueba dos", "Cambia el dos");

		assertThat(body(read(escuela.slug().toUpperCase()).expectStatus().isOk())).containsEntry("version", 2)
				.containsEntry("content", "Texto de prueba dos").containsEntry("summary", "Cambia el dos")
				.containsKeys("publishedAt", "requiredFrom");
		Map<String, Object> first = body(one(escuela.slug(), 1).expectStatus().isOk());
		assertThat(first).containsEntry("content", "Texto de prueba uno").doesNotContainKey("summary");
		one(escuela.slug(), 3).expectStatus().isNotFound();
		// La de otra organización no se lee por el número.
		one(organizations.create().slug(), 1).expectStatus().isNotFound();

		// No hay por dónde cambiarla ni borrarla.
		for (HttpMethod method : List.of(HttpMethod.PUT, HttpMethod.PATCH, HttpMethod.DELETE)) {
			for (String path : List.of(VERSIONS, VERSIONS + "/1", "/api/v1/auth/terms/1")) {
				int status = admin.method(method).uri(path).contentType(MediaType.APPLICATION_JSON)
						.body(Map.of("content", "Otro")).exchange().returnResult(Void.class).getStatus().value();
				assertThat(status).as("%s %s", method, path).isIn(404, 405);
			}
		}
		assertThat(body(one(escuela.slug(), 1))).isEqualTo(first);
	}

	/** Se publica por el servicio, en este hilo, que es de donde se registran los eventos. */
	@Test
	void publicar_lo_anuncia(ApplicationEvents events) {
		TestOrganization escuela = organizations.create();
		UUID admin = escuela.user(Role.ADMIN).id();
		AuthenticatedUser user = new AuthenticatedUser(admin, escuela.id(), UUID.randomUUID(), "ADMIN", Set.of(),
				false);

		TermsVersionView version = TenantScope.call(escuela.id(), () -> {
			TermsDraftView draft = publishing.save(user, null, null, "Texto de prueba", null);
			return publishing.publish(user, draft.id(), draft.revision(), null, true);
		});

		assertThat(events.stream(TermsPublished.class)).singleElement().satisfies(event -> {
			assertThat(event.organizationId()).isEqualTo(escuela.id());
			assertThat(event.version()).isEqualTo(1);
			assertThat(event.publishedBy()).isEqualTo(admin);
			assertThat(event.requiredFrom()).isEqualTo(version.requiredFrom());
			assertThat(event.occurredAt()).isEqualTo(version.publishedAt());
		});
	}

	private void publishText(RestTestClient admin, String content, String summary) {
		publish(admin, body(save(admin, null, null, content, summary).expectStatus().isOk()), null)
				.expectStatus().isCreated();
	}

	private RestTestClient.ResponseSpec read(String slug) {
		return http.get().uri("/api/v1/auth/terms?organization={slug}", slug).exchange();
	}

	private RestTestClient.ResponseSpec one(String slug, int number) {
		return http.get().uri("/api/v1/auth/terms/{number}?organization={slug}", number, slug).exchange();
	}
}
