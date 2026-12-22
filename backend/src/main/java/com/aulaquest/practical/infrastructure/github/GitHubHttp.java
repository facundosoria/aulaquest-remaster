package com.aulaquest.practical.infrastructure.github;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import java.util.function.Supplier;

import com.aulaquest.practical.domain.port.GitHostException;
import com.aulaquest.practical.domain.port.GitHostException.Reason;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * El único lugar que le habla a GitHub por la red.
 *
 * <ul>
 *   <li>No sigue redirecciones: una respuesta 3xx vuelve como cualquier otra y decide quien llamó.</li>
 *   <li>El tiempo límite cuenta desde que sale el pedido hasta el último byte del cuerpo, y el cuerpo tiene un tope
 *       de bytes que fija cada pedido: al pasarlo se corta la conexión.</li>
 *   <li>Lo que falla sale como {@link GitHostException}, armada con el motivo y el status. La causa se descarta a
 *       propósito: un error del cliente HTTP puede llevar un encabezado, y uno de JSON, un pedazo de la respuesta. El
 *       log lleva el nombre de la operación y el status, nunca una dirección ni un cuerpo.</li>
 * </ul>
 */
final class GitHubHttp {

	/** Alcanza de sobra para lo que no es un árbol, un archivo ni una descarga. */
	static final int MAX_JSON_BYTES = 1024 * 1024;

	static final String JSON_TYPE = "application/vnd.github+json";

	private static final Logger LOG = LoggerFactory.getLogger(GitHubHttp.class);

	private final JsonMapper json = JsonMapper.shared();
	private final HttpClient client;
	private final URI apiUrl;
	private final URI webUrl;
	private final Duration timeout;

	GitHubHttp(GitHubSettings settings) {
		this.apiUrl = settings.apiUrl();
		this.webUrl = settings.webUrl();
		this.timeout = settings.timeout();
		this.client = HttpClient.newBuilder()
				.followRedirects(HttpClient.Redirect.NEVER)
				.version(HttpClient.Version.HTTP_1_1)
				.connectTimeout(timeout)
				.build();
	}

	/**
	 * Un pedido al API con una credencial.
	 *
	 * @param operation cómo se nombra en el log: un texto fijo
	 * @param path ya armada con partes revisadas ({@code GitNames})
	 * @param body lo que va como JSON, o {@code null}
	 */
	Reply api(String operation, String method, String path, GitToken credential, Object body) {
		return api(operation, method, path, credential, body, JSON_TYPE, MAX_JSON_BYTES);
	}

	Reply api(String operation, String method, String path, GitToken credential, Object body, String accept,
			int maxBytes) {
		return send(operation, maxBytes, () -> {
			HttpRequest.Builder request = request(URI.create(apiUrl + path), accept)
					.header("X-GitHub-Api-Version", "2022-11-28")
					.header("Authorization", "Bearer " + credential.reveal());
			if (body == null) {
				return request.method(method, BodyPublishers.noBody()).build();
			}
			return request.header("Content-Type", "application/json")
					.method(method, BodyPublishers.ofByteArray(json.writeValueAsBytes(body))).build();
		});
	}

	/** Un formulario al sitio web de GitHub, sin credencial en los encabezados. */
	Reply webForm(String operation, String path, String form) {
		return send(operation, MAX_JSON_BYTES, () -> request(URI.create(webUrl + path), "application/json")
				.header("Content-Type", "application/x-www-form-urlencoded")
				.POST(BodyPublishers.ofString(form)).build());
	}

	/** Una descarga a la que GitHub redirigió: sin {@code Authorization}. */
	Reply download(String operation, URI target, int maxBytes) {
		return send(operation, maxBytes, () -> request(target, "*/*").GET().build());
	}

	private static HttpRequest.Builder request(URI target, String accept) {
		return HttpRequest.newBuilder(target).header("Accept", accept).header("User-Agent", "AulaQuest");
	}

	private Reply send(String operation, int maxBytes, Supplier<HttpRequest> request) {
		CompletableFuture<HttpResponse<Body>> exchange = null;
		try {
			exchange = client.sendAsync(request.get(), head -> new LimitedBody(maxBytes));
			HttpResponse<Body> response = exchange.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
			return new Reply(operation, response.statusCode(), response.headers().firstValue("Location").orElse(null),
					response.body().bytes(), response.body().truncated());
		} catch (TimeoutException e) {
			// Cancelarlo corta la conexión, también con el cuerpo a medio leer.
			exchange.cancel(true);
			throw unavailable(operation, "no respondió a tiempo", null);
		} catch (InterruptedException e) {
			exchange.cancel(true);
			Thread.currentThread().interrupt();
			throw unavailable(operation, "se interrumpió", null);
		} catch (ExecutionException e) {
			// Solo la clase del error (no hay red, no hay TLS): su mensaje puede llevar una dirección.
			throw unavailable(operation, "no se pudo hacer el pedido, " + e.getCause().getClass().getSimpleName(), null);
		} catch (RuntimeException e) {
			throw unavailable(operation, "no se pudo armar el pedido", null);
		}
	}

	/** @param problem un texto fijo: nunca algo que vino de GitHub */
	static GitHostException unavailable(String operation, String problem, Integer status) {
		LOG.warn("GitHub, {}: {}{}", operation, problem, status == null ? "" : " (status " + status + ")");
		return new GitHostException(Reason.UNAVAILABLE, status);
	}

	/**
	 * Una respuesta. No es un record: su {@code toString()} no muestra el cuerpo ni la redirección, que pueden llevar
	 * un token.
	 */
	final class Reply {

		private final String operation;
		private final int status;
		private final String location;
		private final byte[] body;
		private final boolean truncated;

		private Reply(String operation, int status, String location, byte[] body, boolean truncated) {
			this.operation = operation;
			this.status = status;
			this.location = location;
			this.body = body;
			this.truncated = truncated;
		}

		int status() {
			return status;
		}

		Optional<String> location() {
			return Optional.ofNullable(location);
		}

		/** Los bytes que entraron en el tope. */
		byte[] body() {
			return body;
		}

		/** Si el cuerpo seguía después del tope. */
		boolean truncated() {
			return truncated;
		}

		/** La respuesta, si el status es el esperado; si no, el error que corresponde. */
		Reply expect(int expected) {
			if (status != expected) {
				throw failure();
			}
			return this;
		}

		/** El cuerpo entero, sin pasarse del tope. */
		byte[] wholeBody() {
			if (truncated) {
				throw unavailable(operation, "la respuesta es demasiado grande", status);
			}
			return body;
		}

		/** Lee el cuerpo como JSON. Lo que no tenga la forma que {@code reader} espera es {@code UNAVAILABLE}. */
		<T> T read(Function<JsonNode, T> reader) {
			byte[] whole = wholeBody();
			try {
				return reader.apply(json.readTree(whole));
			} catch (RuntimeException e) {
				throw unavailable(operation, "la respuesta no tiene la forma esperada", status);
			}
		}

		/** 404 y 301 (el repositorio cambió de nombre) son {@code NOT_FOUND}; lo demás, {@code UNAVAILABLE}. */
		GitHostException failure() {
			return status == 404 || status == 301 ? new GitHostException(Reason.NOT_FOUND, status)
					: unavailable(operation, "respondió algo que no se esperaba", status);
		}
	}

	/** Los campos obligatorios de un JSON: si falta o es de otro tipo, falla; {@link Reply#read} lo traduce. */
	static JsonNode required(JsonNode node, String field) {
		JsonNode value = node.path(field);
		if (value.isMissingNode() || value.isNull()) {
			throw new IllegalArgumentException("Falta un campo.");
		}
		return value;
	}

	static String text(JsonNode node, String field) {
		JsonNode value = required(node, field);
		if (!value.isString()) {
			throw new IllegalArgumentException("No es un texto.");
		}
		return value.stringValue();
	}

	static boolean bool(JsonNode node, String field) {
		JsonNode value = required(node, field);
		if (!value.isBoolean()) {
			throw new IllegalArgumentException("No es un booleano.");
		}
		return value.booleanValue();
	}

	static long number(JsonNode node, String field) {
		JsonNode value = required(node, field);
		if (!value.isIntegralNumber() || !value.canConvertToLong()) {
			throw new IllegalArgumentException("No es un entero.");
		}
		return value.longValue();
	}

	static JsonNode array(JsonNode node, String field) {
		JsonNode value = required(node, field);
		if (!value.isArray()) {
			throw new IllegalArgumentException("No es una lista.");
		}
		return value;
	}

	private record Body(byte[] bytes, boolean truncated) {
	}

	/** Junta el cuerpo hasta el tope. Si hay un byte más, corta la conexión y se queda con lo que entró. */
	private static final class LimitedBody implements HttpResponse.BodySubscriber<Body> {

		private final CompletableFuture<Body> done = new CompletableFuture<>();
		private final ByteArrayOutputStream received = new ByteArrayOutputStream();
		private final int maxBytes;
		private Flow.Subscription subscription;

		private LimitedBody(int maxBytes) {
			this.maxBytes = maxBytes;
		}

		@Override
		public CompletionStage<Body> getBody() {
			return done;
		}

		@Override
		public void onSubscribe(Flow.Subscription subscription) {
			this.subscription = subscription;
			subscription.request(1);
		}

		@Override
		public void onNext(List<ByteBuffer> buffers) {
			for (ByteBuffer buffer : buffers) {
				byte[] bytes = new byte[Math.min(buffer.remaining(), maxBytes - received.size())];
				buffer.get(bytes);
				received.writeBytes(bytes);
				if (buffer.hasRemaining()) {
					subscription.cancel();
					done.complete(new Body(received.toByteArray(), true));
					return;
				}
			}
			subscription.request(1);
		}

		@Override
		public void onError(Throwable error) {
			done.completeExceptionally(error);
		}

		@Override
		public void onComplete() {
			done.complete(new Body(received.toByteArray(), false));
		}
	}
}
