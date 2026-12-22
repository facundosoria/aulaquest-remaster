package com.aulaquest.ai.infrastructure.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.aulaquest.ai.domain.port.ModelAnswer;
import com.aulaquest.ai.domain.port.ModelPrompt;
import com.aulaquest.ai.domain.port.ProviderFailure;
import com.aulaquest.ai.domain.rules.FailureKind;
import com.aulaquest.ai.domain.rules.PromptMessage;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Contra un servidor de prueba en la propia máquina, con una clave inventada. */
@ExtendWith(OutputCaptureExtension.class)
class OpenAiCompatibleProviderTest {

	private static final String CANARIO = "falsa-aaaa-bbbb";

	private static final String OK = """
			{"choices":[{"message":{"role":"assistant","content":"¿Qué probaste?"}}],
			 "usage":{"prompt_tokens":21,"completion_tokens":4}}""";

	private static final ModelPrompt PROMPT = new ModelPrompt("Guiá con preguntas.",
			List.of(new PromptMessage(PromptMessage.Role.PERSON, "hola"),
					new PromptMessage(PromptMessage.Role.MODEL, "hola, ¿qué tal?"),
					new PromptMessage(PromptMessage.Role.PERSON, "una duda")),
			512);

	private record Received(String method, String path, String query, java.util.Map<String, List<String>> headers,
			String body) {
	}

	private final List<Received> received = new CopyOnWriteArrayList<>();
	private final CountDownLatch release = new CountDownLatch(1);
	private HttpServer server;
	private OpenAiCompatibleProvider provider;

	private volatile int status = 200;
	private volatile String reply = OK;
	private volatile String location;
	private volatile boolean stall;

	@BeforeEach
	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
		server.createContext("/", exchange -> {
			received.add(new Received(exchange.getRequestMethod(), exchange.getRequestURI().getPath(),
					exchange.getRequestURI().getQuery(), java.util.Map.copyOf(exchange.getRequestHeaders()),
					new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
			if (location != null) {
				exchange.getResponseHeaders().add("Location", location);
			}
			byte[] bytes = reply.getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(status, stall ? 0 : bytes.length);
			try (OutputStream out = exchange.getResponseBody()) {
				if (stall) {
					out.write('{');
					out.flush();
					release.await(30, TimeUnit.SECONDS);
				}
				out.write(bytes);
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
			}
		});
		server.start();
		provider = new OpenAiCompatibleProvider(url("/openai/v1/"), "modelo-inventado", CANARIO);
	}

	@AfterEach
	void stop() {
		release.countDown();
		server.stop(0);
	}

	private URI url(String path) {
		return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + path);
	}

	private ProviderFailure failure(Duration timeout) {
		return catchThrowableOfType(ProviderFailure.class, () -> provider.complete(PROMPT, timeout));
	}

	private static String everything(Throwable error) {
		StringWriter out = new StringWriter();
		error.printStackTrace(new PrintWriter(out));
		return error + " " + error.getMessage() + " " + out;
	}

	@Test
	void manda_el_modelo_los_mensajes_la_salida_maxima_y_la_clave_solo_en_authorization() throws Exception {
		ModelAnswer answer = provider.complete(PROMPT, Duration.ofSeconds(5));

		assertThat(answer).isEqualTo(new ModelAnswer("¿Qué probaste?", 21, 4));
		Received request = received.getFirst();
		assertThat(request.method()).isEqualTo("POST");
		assertThat(request.path()).isEqualTo("/openai/v1/chat/completions");
		assertThat(request.query()).isNull();
		JsonNode body = JsonMapper.builder().build().readTree(request.body());
		assertThat(body.propertyNames()).containsExactly("model", "messages", "max_tokens", "store");
		assertThat(body.get("model").asString()).isEqualTo("modelo-inventado");
		assertThat(body.get("max_tokens").asInt()).isEqualTo(512);
		assertThat(body.get("store").isBoolean() && !body.get("store").asBoolean()).isTrue();
		assertThat(body.get("messages").size()).isEqualTo(4);
		assertThat(body.get("messages").valueStream().map(m -> m.get("role").asString()))
				.containsExactly("system", "user", "assistant", "user");
		assertThat(body.get("messages").valueStream().map(m -> m.get("content").asString()))
				.containsExactly("Guiá con preguntas.", "hola", "hola, ¿qué tal?", "una duda");
		assertThat(request.body()).doesNotContain(CANARIO);
		assertThat(request.headers()).allSatisfy((name, values) -> {
			if (name.equalsIgnoreCase("Authorization")) {
				assertThat(values).containsExactly("Bearer " + CANARIO);
			} else {
				assertThat(values.toString()).doesNotContain(CANARIO);
			}
		});
	}

	@ParameterizedTest
	@ValueSource(ints = { 301, 302, 303, 307, 308 })
	void no_sigue_una_redireccion(int redirect) {
		status = redirect;
		location = url("/otro-lado").toString();

		assertThat(failure(Duration.ofSeconds(5)).kind()).isEqualTo(FailureKind.INVALID_REPLY);
		assertThat(received).extracting(Received::path).containsExactly("/openai/v1/chat/completions");
	}

	@ParameterizedTest
	@CsvSource({ "400,HTTP_REJECTED", "401,HTTP_4XX", "403,HTTP_4XX", "429,HTTP_429", "500,HTTP_5XX", "503,HTTP_5XX",
			"204,INVALID_REPLY" })
	void un_error_lleva_solo_la_categoria_aunque_el_cuerpo_traiga_la_clave(int code, FailureKind kind,
			CapturedOutput log) {
		status = code;
		reply = "{\"error\":{\"message\":\"Incorrect API key provided: " + CANARIO + "\"}}";
		if (code == 204) {
			reply = "";
		}

		ProviderFailure failure = failure(Duration.ofSeconds(5));

		assertThat(failure.kind()).isEqualTo(kind);
		assertThat(failure.getCause()).isNull();
		assertThat(everything(failure)).doesNotContain(CANARIO).doesNotContain("Incorrect");
		assertThat(log.getAll()).doesNotContain(CANARIO);
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"no es json falsa-aaaa-bbbb",
			"{\"choices\":[]}",
			"{\"choices\":[{\"message\":{\"content\":null}}]}",
			"{\"choices\":[{\"message\":{\"content\":7}}]}",
			"{\"choices\":[{\"message\":{\"content\":\"tu clave es falsa-aaaa-bbbb\"}}]}",
			"{\"choices\":[{\"message\":{\"content\":\"falsa-aaaa\\u200b-bb\\nbb\"}}]}",
	})
	void una_respuesta_que_no_se_entiende_o_repite_la_clave_se_descarta(String body) {
		reply = body;

		ProviderFailure failure = failure(Duration.ofSeconds(5));

		assertThat(failure.kind()).isEqualTo(FailureKind.INVALID_REPLY);
		assertThat(failure.getCause()).isNull();
		assertThat(everything(failure)).doesNotContain(CANARIO);
	}

	/** No es una falla del proveedor: la puerta la toma como respuesta vacía y no le corta la IA a los demás. */
	@ParameterizedTest
	@ValueSource(strings = {
			"{\"content\":null,\"refusal\":\"No puedo ayudar con eso\"}",
			"{\"refusal\":\"No puedo ayudar con eso\"}",
			"{\"content\":null},\"finish_reason\":\"content_filter\"",
	})
	void si_el_modelo_se_niega_a_contestar_vuelve_sin_texto_y_con_sus_tokens(String message) throws Exception {
		reply = "{\"choices\":[{\"message\":" + message
				+ "}],\"usage\":{\"prompt_tokens\":30,\"completion_tokens\":4}}";

		assertThat(provider.complete(PROMPT, Duration.ofSeconds(5))).isEqualTo(new ModelAnswer(null, 30, 4));
	}

	@Test
	void sin_cuenta_de_tokens_quedan_en_nulo() throws Exception {
		reply = "{\"choices\":[{\"message\":{\"content\":\"sí\"}}],\"usage\":{\"prompt_tokens\":-1,"
				+ "\"completion_tokens\":99999999999}}";

		assertThat(provider.complete(PROMPT, Duration.ofSeconds(5))).isEqualTo(new ModelAnswer("sí", null, Integer.MAX_VALUE));
	}

	@Test
	void una_respuesta_de_mas_de_un_mebibyte_se_corta() {
		reply = "{\"choices\":[{\"message\":{\"content\":\"" + "a".repeat(OpenAiCompatibleProvider.MAX_BODY) + "\"}}]}";

		assertThat(failure(Duration.ofSeconds(5)).kind()).isEqualTo(FailureKind.INVALID_REPLY);
	}

	/** El plazo vale también cuando los encabezados ya llegaron y el cuerpo no termina nunca. */
	@Test
	void un_cuerpo_que_no_termina_se_corta_al_vencer_el_plazo() {
		stall = true;
		long started = System.nanoTime();

		assertThat(failure(Duration.ofMillis(500)).kind()).isEqualTo(FailureKind.TIMEOUT);
		assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(5));
	}

	/** El status alcanza: un cuerpo de error que no termina no se espera ni cambia la categoría. */
	@ParameterizedTest
	@CsvSource({ "401,HTTP_4XX", "429,HTTP_429", "500,HTTP_5XX", "302,INVALID_REPLY" })
	void un_error_con_el_cuerpo_sin_terminar_se_informa_por_su_status(int code, FailureKind kind) {
		status = code;
		stall = true;
		long started = System.nanoTime();

		assertThat(failure(Duration.ofSeconds(10)).kind()).isEqualTo(kind);
		assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(5));
	}

	@Test
	void sin_nadie_escuchando_es_falla_de_conexion() throws IOException {
		int port;
		try (ServerSocket socket = new ServerSocket(0)) {
			port = socket.getLocalPort();
		}
		provider = new OpenAiCompatibleProvider(URI.create("http://127.0.0.1:" + port), "modelo-inventado", CANARIO);

		ProviderFailure failure = failure(Duration.ofSeconds(5));

		assertThat(failure.kind()).isEqualTo(FailureKind.CONNECTION);
		assertThat(everything(failure)).doesNotContain(CANARIO);
	}

	@Test
	void sin_plazo_no_se_llama() {
		assertThat(failure(Duration.ZERO).kind()).isEqualTo(FailureKind.TIMEOUT);
		assertThat(received).isEmpty();
	}
}
