package com.aulaquest.ai.infrastructure.provider;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import com.aulaquest.ai.domain.port.ModelAnswer;
import com.aulaquest.ai.domain.port.ModelPrompt;
import com.aulaquest.ai.domain.port.ModelProvider;
import com.aulaquest.ai.domain.port.ProviderFailure;
import com.aulaquest.ai.domain.rules.FailureKind;
import com.aulaquest.ai.domain.rules.PromptMessage;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Un proveedor con la API de chat de OpenAI ({@code POST {base-url}/chat/completions}): Groq, OpenAI o un
 * servidor propio. Manda el modelo, los mensajes, la salida máxima y {@code store: false}; no manda un
 * identificador de usuario. La clave va solo en {@code Authorization}, a la dirección configurada: no sigue
 * redirecciones.
 *
 * <p>El plazo cubre toda la llamada, también la lectura del cuerpo. Una respuesta de más de 1 MiB se corta. De un
 * error no se lee el cuerpo: la falla lleva solo su categoría. Una respuesta que repite la clave se descarta.
 *
 * <p>400, 413 y 422 son un rechazo de ese pedido; los demás 4xx, del proveedor. Un 200 cuyo cuerpo se corta es una
 * respuesta inservible (ya se pudo cobrar), no una falla de conexión. Una cuenta de tokens que no entra en un
 * {@code int} se informa como el mayor {@code int}: quien la anota la acota.
 */
public class OpenAiCompatibleProvider implements ModelProvider {

	static final int MAX_BODY = 1 << 20;

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final URI endpoint;
	private final String model;
	private final String apiKey;
	private final HttpClient client;

	public OpenAiCompatibleProvider(URI baseUrl, String model, String apiKey) {
		String base = baseUrl.toString();
		while (base.endsWith("/")) {
			base = base.substring(0, base.length() - 1);
		}
		this.endpoint = URI.create(base + "/chat/completions");
		this.model = Objects.requireNonNull(model);
		this.apiKey = Objects.requireNonNull(apiKey);
		HttpClient.Builder builder = HttpClient.newBuilder()
				.version(HttpClient.Version.HTTP_1_1)
				.followRedirects(HttpClient.Redirect.NEVER);
		// Sin cifrar solo se habla con la propia máquina: que un proxy del sistema no vea la clave.
		if ("http".equalsIgnoreCase(baseUrl.getScheme())) {
			builder.proxy(HttpClient.Builder.NO_PROXY);
		}
		this.client = builder.build();
	}

	@Override
	public String id() {
		return "openai-compatible";
	}

	@Override
	public ModelAnswer complete(ModelPrompt prompt, Duration timeout) throws ProviderFailure {
		if (!timeout.isPositive()) {
			throw new ProviderFailure(FailureKind.TIMEOUT);
		}
		HttpRequest request = HttpRequest.newBuilder(endpoint)
				.timeout(timeout)
				.header("Authorization", "Bearer " + apiKey)
				.header("Content-Type", "application/json")
				.header("Accept", "application/json")
				.POST(HttpRequest.BodyPublishers.ofByteArray(body(prompt)))
				.build();
		HttpResponse<byte[]> response = send(request, timeout);
		int status = response.statusCode();
		if (status == 429) {
			throw new ProviderFailure(FailureKind.HTTP_429);
		}
		if (status >= 500) {
			throw new ProviderFailure(FailureKind.HTTP_5XX);
		}
		if (status == 400 || status == 413 || status == 422) {
			throw new ProviderFailure(FailureKind.HTTP_REJECTED);
		}
		if (status >= 400) {
			throw new ProviderFailure(FailureKind.HTTP_4XX);
		}
		if (status != 200) {
			throw new ProviderFailure(FailureKind.INVALID_REPLY);
		}
		return answer(response.body());
	}

	private byte[] body(ModelPrompt prompt) {
		List<Map<String, String>> messages = new ArrayList<>();
		messages.add(Map.of("role", "system", "content", prompt.instruction()));
		for (PromptMessage message : prompt.messages()) {
			messages.add(Map.of("role", message.role() == PromptMessage.Role.PERSON ? "user" : "assistant",
					"content", message.text()));
		}
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("model", model);
		body.put("messages", messages);
		body.put("max_tokens", prompt.maxOutputTokens());
		body.put("store", false);
		return JSON.writeValueAsBytes(body);
	}

	private HttpResponse<byte[]> send(HttpRequest request, Duration timeout) throws ProviderFailure {
		AtomicBoolean answered = new AtomicBoolean();
		CompletableFuture<HttpResponse<byte[]>> pending = client.sendAsync(request, info -> {
			if (info.statusCode() != 200) {
				return new NoBody();
			}
			answered.set(true);
			return new LimitedBody();
		});
		try {
			// El plazo del pedido termina al llegar los encabezados; este cubre también el cuerpo.
			return pending.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
		} catch (TimeoutException late) {
			pending.cancel(true);
			throw new ProviderFailure(FailureKind.TIMEOUT);
		} catch (InterruptedException interrupted) {
			pending.cancel(true);
			Thread.currentThread().interrupt();
			throw new ProviderFailure(FailureKind.TIMEOUT);
		} catch (ExecutionException failed) {
			FailureKind kind = kindOf(failed);
			throw new ProviderFailure(
					kind == FailureKind.CONNECTION && answered.get() ? FailureKind.INVALID_REPLY : kind);
		}
	}

	private static FailureKind kindOf(Throwable failure) {
		for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
			if (cause instanceof TooLong) {
				return FailureKind.INVALID_REPLY;
			}
			if (cause instanceof HttpConnectTimeoutException) {
				return FailureKind.CONNECTION;
			}
			if (cause instanceof HttpTimeoutException) {
				return FailureKind.TIMEOUT;
			}
		}
		return FailureKind.CONNECTION;
	}

	private ModelAnswer answer(byte[] body) throws ProviderFailure {
		JsonNode root;
		try {
			root = JSON.readTree(body);
		} catch (JacksonException unreadable) {
			// Sin la causa: su mensaje copia parte del cuerpo.
			throw new ProviderFailure(FailureKind.INVALID_REPLY);
		}
		JsonNode choice = root.path("choices").path(0);
		JsonNode content = choice.path("message").path("content");
		boolean refused = isMissing(content) && isRefusal(choice);
		if (!refused && (!content.isString() || repeatsKey(content.asString()))) {
			throw new ProviderFailure(FailureKind.INVALID_REPLY);
		}
		JsonNode usage = root.path("usage");
		return new ModelAnswer(refused ? null : content.asString(), tokens(usage.path("prompt_tokens")),
				tokens(usage.path("completion_tokens")));
	}

	private static boolean isMissing(JsonNode node) {
		return node.isMissingNode() || node.isNull();
	}

	/** El modelo se negó a contestar: lo provoca el pedido, no es una respuesta rota. */
	private static boolean isRefusal(JsonNode choice) {
		JsonNode reason = choice.path("finish_reason");
		return choice.path("message").path("refusal").isString()
				|| reason.isString() && reason.asString().equals("content_filter");
	}

	/** Ni entera ni cortada por caracteres que después se limpian. */
	private boolean repeatsKey(String content) {
		StringBuilder visible = new StringBuilder(content.length());
		content.chars().filter(c -> c > 0x20 && c < 0x7F).forEach(c -> visible.append((char) c));
		return visible.indexOf(apiKey) >= 0;
	}

	private static Integer tokens(JsonNode node) {
		if (node.isNumber() && node.asDouble() > Integer.MAX_VALUE) {
			return Integer.MAX_VALUE;
		}
		return node.isIntegralNumber() && node.canConvertToInt() && node.asInt() >= 0 ? node.asInt() : null;
	}

	/** Da la respuesta por terminada con los encabezados y corta la conexión: el cuerpo de un error no se espera. */
	private static final class NoBody implements HttpResponse.BodySubscriber<byte[]> {

		@Override
		public CompletionStage<byte[]> getBody() {
			return CompletableFuture.completedFuture(new byte[0]);
		}

		@Override
		public void onSubscribe(Flow.Subscription subscription) {
			subscription.cancel();
		}

		@Override
		public void onNext(List<ByteBuffer> buffers) {
		}

		@Override
		public void onError(Throwable failure) {
		}

		@Override
		public void onComplete() {
		}
	}

	private static final class TooLong extends IOException {
	}

	/** Junta el cuerpo hasta {@link #MAX_BODY} bytes y corta la conexión si pasa. */
	private static final class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {

		private final CompletableFuture<byte[]> result = new CompletableFuture<>();
		private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		private Flow.Subscription subscription;

		@Override
		public CompletionStage<byte[]> getBody() {
			return result;
		}

		@Override
		public void onSubscribe(Flow.Subscription value) {
			subscription = value;
			subscription.request(1);
		}

		@Override
		public void onNext(List<ByteBuffer> buffers) {
			for (ByteBuffer buffer : buffers) {
				if (bytes.size() + buffer.remaining() > MAX_BODY) {
					subscription.cancel();
					result.completeExceptionally(new TooLong());
					return;
				}
				byte[] chunk = new byte[buffer.remaining()];
				buffer.get(chunk);
				bytes.writeBytes(chunk);
			}
			subscription.request(1);
		}

		@Override
		public void onError(Throwable failure) {
			result.completeExceptionally(failure);
		}

		@Override
		public void onComplete() {
			result.complete(bytes.toByteArray());
		}
	}
}
