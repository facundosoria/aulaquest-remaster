package com.aulaquest.ai.infrastructure.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.util.List;

import com.aulaquest.ai.domain.port.ModelPrompt;
import com.aulaquest.ai.domain.port.ProviderFailure;
import com.aulaquest.ai.domain.rules.FailureKind;
import com.aulaquest.ai.domain.rules.PromptMessage;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Qué rechazo es del pedido y cuál del proveedor, y una cuenta de tokens que no entra en un {@code int}. */
class FallasDelProveedorTest {

	private static final ModelPrompt PROMPT = new ModelPrompt("Guiá con preguntas.",
			List.of(new PromptMessage(PromptMessage.Role.PERSON, "hola")), 512);

	@ParameterizedTest
	@CsvSource({ "413,HTTP_REJECTED", "422,HTTP_REJECTED", "404,HTTP_4XX", "408,HTTP_4XX" })
	void un_413_o_un_422_son_del_pedido_y_los_demas_del_proveedor(int status, FailureKind kind) throws IOException {
		try (Server server = new Server(status, "")) {
			assertThat(catchThrowableOfType(ProviderFailure.class, () -> server.complete()).kind()).isEqualTo(kind);
		}
	}

	@Test
	void una_cuenta_con_decimales_que_no_entra_en_un_int_es_el_mayor_int() throws Exception {
		try (Server server = new Server(200, "{\"choices\":[{\"message\":{\"content\":\"sí\"}}],"
				+ "\"usage\":{\"prompt_tokens\":1e12,\"completion_tokens\":12.5}}")) {
			assertThat(server.complete().inputTokens()).isEqualTo(Integer.MAX_VALUE);
			assertThat(server.complete().outputTokens()).isNull();
		}
	}

	private static final class Server implements AutoCloseable {

		private final HttpServer server;

		Server(int status, String body) throws IOException {
			server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			server.createContext("/", exchange -> {
				exchange.getRequestBody().readAllBytes();
				byte[] bytes = body.getBytes(java.nio.charset.StandardCharsets.UTF_8);
				exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
				exchange.getResponseBody().write(bytes);
				exchange.close();
			});
			server.start();
		}

		com.aulaquest.ai.domain.port.ModelAnswer complete() throws ProviderFailure {
			return new OpenAiCompatibleProvider(URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
					"modelo-inventado", "falsa-dddd").complete(PROMPT, Duration.ofSeconds(5));
		}

		@Override
		public void close() {
			server.stop(0);
		}
	}
}
