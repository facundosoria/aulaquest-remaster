package com.aulaquest.identity;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/** El borrador de los términos y publicarlo. Criterios 2 y 3, y lo del criterio 4 que no necesita hilos. */
@IntegrationTest
class PublicarTerminosIT {

	static final String DRAFT = "/api/v1/terms/draft";
	static final String VERSIONS = "/api/v1/terms/versions";

	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;

	@Autowired
	PublicarTerminosIT(TestOrganizations organizations, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.jdbc = jdbc;
	}

	@Test
	void el_administrador_guarda_un_borrador_lo_publica_y_queda_como_version_1_con_su_aceptacion() {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);
		String text = "Texto de prueba\r\nCanción\tñandú 🙂\n  con espacios al final  \n";

		Map<String, Object> draft = body(save(admin, null, null, text, null).expectStatus().isOk());
		assertThat(body(admin.get().uri(DRAFT).exchange().expectStatus().isOk())).isEqualTo(draft)
				.containsEntry("content", text).containsEntry("revision", 0);
		Instant before = Instant.now();

		Map<String, Object> version = body(publish(admin, draft, null).expectStatus().isCreated());

		assertThat(version).containsEntry("version", 1).containsEntry("content", text);
		Instant published = Instant.parse((String) version.get("publishedAt"));
		assertThat(published).isBetween(before.minusSeconds(1), Instant.now().plusSeconds(1));
		assertThat(Duration.between(published, Instant.parse((String) version.get("requiredFrom"))))
				.isEqualTo(Duration.ofDays(15));
		admin.get().uri(DRAFT).exchange().expectStatus().isNotFound();
		assertThat(jdbc.queryForObject(
				"select content from identity_terms_version where organization_id = ?", String.class, escuela.id()))
				.isEqualTo(text);
		assertThat(jdbc.queryForObject("""
				select content_sha256 = encode(sha256(convert_to(content, 'UTF8')), 'hex')
				from identity_terms_version where organization_id = ?""", Boolean.class, escuela.id())).isTrue();
		assertThat(jdbc.queryForList("""
				select a.account_id, a.number, a.step from identity_terms_acceptance a where a.organization_id = ?""",
				escuela.id())).containsExactly(
						Map.of("account_id", escuela.user(Role.ADMIN).id(), "number", 1, "step", "PUBLICATION"));
	}

	@Test
	void solo_el_administrador_de_esa_organizacion() {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);
		Map<String, Object> draft = body(save(admin, null, null, "Texto de prueba", null).expectStatus().isOk());

		for (Role role : List.of(Role.GESTOR, Role.PROFESSOR, Role.STUDENT)) {
			RestTestClient other = escuela.as(role);
			other.get().uri(DRAFT).exchange().expectStatus().isForbidden();
			save(other, draft.get("id"), 0, "Texto de prueba ajeno", null).expectStatus().isForbidden();
			discard(other, draft).expectStatus().isForbidden();
			publish(other, draft, null).expectStatus().isForbidden();
		}
		// Otra organización no lo ve, no lo cambia, no lo descarta ni lo publica.
		RestTestClient foreign = organizations.create().as(Role.ADMIN);
		foreign.get().uri(DRAFT).exchange().expectStatus().isNotFound();
		save(foreign, draft.get("id"), 0, "Texto de prueba ajeno", null).expectStatus().isEqualTo(409);
		discard(foreign, draft).expectStatus().isEqualTo(409);
		publish(foreign, draft, null).expectStatus().isEqualTo(409);

		assertThat(body(admin.get().uri(DRAFT).exchange().expectStatus().isOk())).isEqualTo(draft);
		assertThat(versions(escuela.id())).isZero();
	}

	@Test
	void lo_que_no_cumple_es_400_y_no_se_publica() {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);
		for (String content : new String[] { "", "   ", "Texto de prueba\u0007", "a".repeat(100_001), null }) {
			save(admin, null, null, content, null).expectStatus().isBadRequest();
		}
		save(admin, null, null, "Texto de prueba", "a".repeat(1_001)).expectStatus().isBadRequest();
		save(admin, UUID.randomUUID(), null, "Texto de prueba", null).expectStatus().isBadRequest();
		admin.get().uri(DRAFT).exchange().expectStatus().isNotFound();

		// 100.000 caracteres de tres bytes cada uno entran.
		String longest = "한".repeat(100_000);
		Map<String, Object> draft = body(save(admin, null, null, longest, null).expectStatus().isOk());
		publish(admin, draft, 6).expectStatus().isBadRequest();
		publish(admin, draft, 91).expectStatus().isBadRequest();
		post(admin, VERSIONS, Map.of("draftId", draft.get("id"), "draftRevision", 0)).expectStatus().isBadRequest();
		post(admin, VERSIONS, Map.of("draftId", draft.get("id"), "draftRevision", 0, "accept", false))
				.expectStatus().isBadRequest();
		assertThat(versions(escuela.id())).isZero();
		assertThat(body(publish(admin, draft, 7).expectStatus().isCreated())).containsEntry("content", longest);

		// Desde la segunda hace falta el resumen.
		Map<String, Object> second = body(save(admin, null, null, "Texto de prueba dos", "  ")
				.expectStatus().isOk());
		publish(admin, second, 90).expectStatus().isBadRequest();
		assertThat(versions(escuela.id())).isOne();
		second = body(save(admin, second.get("id"), 0, "Texto de prueba dos", "Cambia el punto dos")
				.expectStatus().isOk());
		assertThat(body(publish(admin, second, 90).expectStatus().isCreated())).containsEntry("version", 2)
				.containsEntry("summary", "Cambia el punto dos");
	}

	@Test
	void con_un_borrador_que_ya_no_es_el_que_se_leyo_es_409() {
		TestOrganization escuela = organizations.create();
		RestTestClient ana = escuela.as(Role.ADMIN);
		Map<String, Object> read = body(save(ana, null, null, "Texto de prueba de Ana", null).expectStatus().isOk());
		// Cambió desde que se leyó.
		Map<String, Object> changed = body(save(ana, read.get("id"), 0, "Texto de prueba cambiado", null)
				.expectStatus().isOk());
		assertThat(changed).containsEntry("revision", 1);
		save(ana, read.get("id"), 0, "Otro", null).expectStatus().isEqualTo(409);
		save(ana, null, null, "Otro", null).expectStatus().isEqualTo(409);
		discard(ana, read).expectStatus().isEqualTo(409);
		publish(ana, read, null).expectStatus().isEqualTo(409);

		// Bruno lo descarta y guarda otro: vuelve a la revisión 0, pero no es el que Ana leyó.
		discard(ana, changed).expectStatus().isNoContent();
		Map<String, Object> bruno = body(save(ana, null, null, "Texto de prueba de Bruno", null)
				.expectStatus().isOk());
		assertThat(bruno).containsEntry("revision", 0);
		publish(ana, read, null).expectStatus().isEqualTo(409);
		save(ana, read.get("id"), 0, "Otro", null).expectStatus().isEqualTo(409);
		discard(ana, read).expectStatus().isEqualTo(409);
		assertThat(versions(escuela.id())).isZero();

		// Repetir el pedido de publicar no suma una versión, tampoco con otro borrador ya guardado.
		publish(ana, bruno, null).expectStatus().isCreated();
		publish(ana, bruno, null).expectStatus().isEqualTo(409);
		save(ana, null, null, "Texto de prueba siguiente", "Resumen").expectStatus().isOk();
		publish(ana, bruno, null).expectStatus().isEqualTo(409);
		assertThat(versions(escuela.id())).isOne();
	}

	private int versions(UUID organization) {
		return jdbc.queryForObject("select count(*) from identity_terms_version where organization_id = ?",
				Integer.class, organization);
	}

	static RestTestClient.ResponseSpec save(RestTestClient client, Object id, Integer revision, String content,
			String summary) {
		Map<String, Object> request = new HashMap<>();
		request.put("id", id);
		request.put("revision", revision);
		request.put("content", content);
		request.put("summary", summary);
		return client.put().uri(DRAFT).contentType(MediaType.APPLICATION_JSON).body(request).exchange();
	}

	static RestTestClient.ResponseSpec publish(RestTestClient client, Map<String, Object> draft, Integer graceDays) {
		Map<String, Object> request = new HashMap<>(Map.of("draftId", draft.get("id"), "draftRevision",
				draft.get("revision"), "accept", true));
		request.put("graceDays", graceDays);
		return post(client, VERSIONS, request);
	}

	private static RestTestClient.ResponseSpec discard(RestTestClient client, Map<String, Object> draft) {
		return client.delete().uri(DRAFT + "?id={id}&revision={revision}", draft.get("id"), draft.get("revision"))
				.exchange();
	}

	private static RestTestClient.ResponseSpec post(RestTestClient client, String path, Object body) {
		return client.post().uri(path).contentType(MediaType.APPLICATION_JSON).body(body).exchange();
	}

	static Map<String, Object> body(RestTestClient.ResponseSpec response) {
		return response.expectBody(new ParameterizedTypeReference<Map<String, Object>>() { }).returnResult()
				.getResponseBody();
	}
}
