package com.aulaquest.ai;

import static com.aulaquest.ai.Aula.escribir;
import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.get;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.items;
import static com.aulaquest.challenges.Desafios.problema;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.ai.domain.port.OrgSettings;
import com.aulaquest.ai.domain.rules.PromptMessage;
import com.aulaquest.challenges.ContenidoPractico;
import com.aulaquest.challenges.Desafios;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.ScriptedModelProvider;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestSession;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

/** Criterio 24 por los cinco endpoints: dos organizaciones, y dos alumnos del mismo desafío. */
@IntegrationTest
class AislamientoIaIT {

	private static final String SETTINGS = "/api/v1/ai/settings";

	@Autowired
	private TestOrganizations organizations;
	@Autowired
	private AccountService accounts;
	@Autowired
	private RestTestClient http;

	private record Companera(RestTestClient client, UUID intento) {
	}

	@Test
	void ni_los_topes_ni_el_consumo_ni_las_conversaciones_cruzan(@Autowired OrgSettings settings,
			@Autowired ContenidoPractico practico, @Autowired ScriptedModelProvider model) {
		Aula una = Aula.armar(organizations, accounts, http, settings, practico);
		Aula otra = Aula.armar(organizations, accounts, http, settings, practico);
		Companera companera = companera(una);
		RestTestClient admin = una.escuela().as(Role.ADMIN);
		RestTestClient otroAdmin = otra.escuela().as(Role.ADMIN);
		// En la primera organización: dos llamadas por día, una por alumno.
		admin.put().uri(SETTINGS).contentType(MediaType.APPLICATION_JSON).body(Map.of("enabled", true,
				"tutorEnabled", true, "limits", Map.of("orgDailyCalls", 2, "orgDailyTokens", 1_000_000,
						"orgDailyCostUsd", new BigDecimal("5"), "userDailyCalls", 1, "userDailyTokens", 100_000,
						"tutorMessagesPerChallenge", 15)))
				.exchange().expectStatus().isOk();
		model.reset();

		escribir(una.alumna(), una.intento(), "de la primera alumna").expectStatus().isOk();
		problema(escribir(una.alumna(), una.intento(), "otra"), 429, "ai-quota-exceeded");
		// El tope de una alumna no es el de su compañera, y al modelo no le va la conversación ajena.
		escribir(companera.client(), companera.intento(), "de la compañera").expectStatus().isOk();
		assertThat(model.prompts().getLast().messages()).extracting(PromptMessage::text)
				.containsExactly("de la compañera");
		// El de la organización las alcanza a las dos, y a la otra organización no.
		problema(escribir(companera.client(), companera.intento(), "otra"), 429, "ai-quota-exceeded");
		escribir(otra.alumna(), otra.intento(), "de la otra escuela").expectStatus().isOk();

		assertThat(conversation(una.alumna(), una.intento())).containsExactly("de la primera alumna",
				"Respuesta de prueba.");
		assertThat(conversation(companera.client(), companera.intento())).containsExactly("de la compañera",
				"Respuesta de prueba.");
		for (Object[] ajeno : new Object[][] {{una.alumna(), companera.intento()},
				{companera.client(), una.intento()}, {otra.alumna(), una.intento()}, {una.alumna(), otra.intento()}}) {
			RestTestClient client = (RestTestClient) ajeno[0];
			UUID intento = (UUID) ajeno[1];
			problema(get(client, Aula.URL, intento), 404, "not-found");
			problema(escribir(client, intento, "hola"), 404, "not-found");
		}

		assertThat(calls(admin)).isEqualTo(2);
		assertThat(calls(otroAdmin)).isEqualTo(1);
		assertThat(body(otroAdmin.get().uri(SETTINGS).exchange().expectStatus().isOk()).get("limits").toString())
				.contains("orgDailyCalls=2000,", "userDailyCalls=60,");
	}

	/** Otra alumna de la misma cohorte, con su intento del mismo desafío. */
	private Companera companera(Aula aula) {
		TestOrganization escuela = aula.escuela();
		String correo = "zq-" + UUID.randomUUID().toString().substring(0, 8) + "@aulaquest.test";
		TenantScope.run(escuela.id(),
				() -> accounts.provision(correo, "Berta", "Inventada", "clave de prueba", Role.STUDENT, false));
		TestSession session = TestOrganization.sessionIn(
				escuela.login(correo, "clave de prueba").expectStatus().isOk().returnResult());
		RestTestClient client = http.mutate().defaultCookie(TestSession.ACCESS_COOKIE, session.accessToken()).build();
		Desafios.validado(aula.curso().docente(), client, aula.curso().cohorte(), "LEG-" + correo.substring(3, 11));
		return new Companera(client, id(abrir(client, aula.desafio()).expectStatus().isCreated()));
	}

	private static List<String> conversation(RestTestClient client, UUID intento) {
		return items(get(client, Aula.URL, intento).expectStatus().isOk()).stream()
				.map(item -> (String) ((Map<?, ?>) item).get("text")).toList();
	}

	private static int calls(RestTestClient admin) {
		String today = LocalDate.now(ZoneOffset.UTC).toString();
		return admin.get().uri("/api/v1/ai/usage?from={from}&to={to}", today, today).exchange().expectStatus().isOk()
				.expectBody(new ParameterizedTypeReference<List<Map<String, Object>>>() { }).returnResult()
				.getResponseBody().stream().mapToInt(day -> (Integer) day.get("calls")).sum();
	}
}
