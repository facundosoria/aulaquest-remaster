package com.aulaquest.ai;

import static com.aulaquest.ai.Aula.escribir;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import com.aulaquest.ai.domain.port.AiInstallation;
import com.aulaquest.ai.domain.port.ModelProvider;
import com.aulaquest.ai.domain.port.OrgSettings;
import com.aulaquest.ai.infrastructure.config.AiConfig;
import com.aulaquest.ai.infrastructure.config.AiProperties;
import com.aulaquest.challenges.ContenidoPractico;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.boot.logging.LogLevel;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Criterio 4 de punta a punta: con el adaptador real y una clave inventada, contra un servidor local que la
 * devuelve, la clave no aparece en ninguna respuesta de la API, en ninguna tabla de {@code ai} ni en el log.
 */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class SecretosIaIT {

	private static final String CANARIO = "falsa-cccc-dddd";

	@Autowired
	private ApplicationContext context;
	@Autowired
	private Environment environment;
	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void la_clave_no_sale_en_respuestas_ni_en_la_base_ni_en_el_log(CapturedOutput output,
			@Autowired TestOrganizations organizations, @Autowired AccountService accounts,
			@Autowired RestTestClient http, @Autowired OrgSettings settings, @Autowired ContenidoPractico practico)
			throws IOException {
		Aula aula = Aula.armar(organizations, accounts, http, settings, practico);
		List<String> authorizations = new CopyOnWriteArrayList<>();
		List<String> responses = new ArrayList<>();
		// El primer pedido es un 401 con la clave en el cuerpo; el segundo, un 200 que la repite como respuesta.
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			authorizations.add(exchange.getRequestHeaders().getFirst("Authorization"));
			exchange.getRequestBody().readAllBytes();
			boolean first = authorizations.size() == 1;
			byte[] body = (first ? "{\"error\":{\"message\":\"Clave inválida: " + CANARIO + "\"}}"
					: "{\"choices\":[{\"message\":{\"content\":\"Tu clave es " + CANARIO + "\"}}]}")
					.getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(first ? 401 : 200, body.length);
			try (OutputStream out = exchange.getResponseBody()) {
				out.write(body);
			}
		});
		server.start();
		LoggingSystem logging = LoggingSystem.get(getClass().getClassLoader());
		logging.setLogLevel("com.aulaquest", LogLevel.TRACE);
		try {
			// El cableado real, desde la configuración: también lo que se loguee al armar el cliente queda capturado.
			AiProperties properties = new Binder(new MapConfigurationPropertySource(Map.of(
					"aulaquest.ai.provider", "openai-compatible",
					"aulaquest.ai.base-url", "http://127.0.0.1:" + server.getAddress().getPort() + "/v1",
					"aulaquest.ai.model", "modelo-inventado", "aulaquest.ai.api-key", CANARIO,
					"aulaquest.ai.usd-per-1k-tokens", "0.0006")))
					.bindOrCreate("aulaquest.ai", AiProperties.class);
			AiConfig config = new AiConfig();
			ModelProvider provider = ReflectionTestUtils.invokeMethod(config, "aiModelProvider", properties,
					environment);
			AiInstallation installation = ReflectionTestUtils.invokeMethod(config, "aiInstallation", properties, 20, 5,
					java.time.Duration.ofMinutes(10));

			try (Instalada installed = new Instalada(context, provider, installation)) {
				responses.add(text(escribir(aula.alumna(), aula.intento(), "¿Cómo empiezo?").expectStatus()
						.isEqualTo(503)));
				responses.add(text(escribir(aula.alumna(), aula.intento(), "¿Y ahora?").expectStatus()
						.isEqualTo(503)));
				responses.add(text(aula.alumna().get().uri(Aula.URL, aula.intento()).exchange().expectStatus().isOk()));
				RestTestClient admin = aula.escuela().as(Role.ADMIN);
				String view = text(admin.get().uri("/api/v1/ai/settings").exchange().expectStatus().isOk());
				assertThat(view).contains("openai-compatible", "modelo-inventado");
				responses.add(view);
				responses.add(text(admin.get()
						.uri("/api/v1/ai/usage?from={day}&to={day}", today(), today()).exchange().expectStatus()
						.isOk()));
			}
		} finally {
			logging.setLogLevel("com.aulaquest", LogLevel.INFO);
			server.stop(0);
		}

		// La clave sí salió, y solo hacia el proveedor.
		assertThat(authorizations).containsExactly("Bearer " + CANARIO, "Bearer " + CANARIO);
		assertThat(responses).hasSize(5).allSatisfy(response -> assertThat(response).doesNotContain(CANARIO));
		for (String table : List.of("ai_usage", "ai_tutor_message", "ai_quota_counter", "ai_org_settings")) {
			assertThat(jdbc.queryForObject("SELECT count(*) FROM " + table + " t WHERE t::text LIKE ?", Integer.class,
					"%" + CANARIO + "%")).as(table).isZero();
		}
		// Hubo qué mirar: las dos fallas quedaron en el consumo y en el log.
		assertThat(jdbc.queryForList("SELECT failure FROM ai_usage WHERE organization_id = ? ORDER BY failure",
				String.class, aula.escuela().id())).containsExactly("HTTP_4XX", "INVALID_REPLY");
		assertThat(output.getAll()).contains("Falló un pedido a la IA").doesNotContain(CANARIO);
	}

	private static String today() {
		return java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString();
	}

	/** El cuerpo y los encabezados. */
	private static String text(RestTestClient.ResponseSpec response) {
		EntityExchangeResult<String> result = response.expectBody(String.class).returnResult();
		return result.getResponseHeaders() + " " + result.getResponseBody();
	}
}
