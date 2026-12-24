package com.aulaquest.grader.client;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodySubscriber;
import java.net.http.HttpResponse.BodySubscribers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.aulaquest.grader.client.MonolithException.Kind;
import com.aulaquest.grader.config.GraderConfig;
import com.aulaquest.grader.config.Profile;
import com.aulaquest.grader.job.Job;
import com.aulaquest.grader.job.Lease;
import com.aulaquest.grader.job.Result;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadConstraints;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * El contrato del worker ({@code grading/plan.md}, "API del worker"): pedir trabajo, bajar sus dos archivos y mandar
 * el resultado. No hay un pedido para renovar el lease. Todo pedido tiene un plazo que incluye el cuerpo, las
 * respuestas tienen un tope y no se siguen redirecciones.
 *
 * <p>Se repiten, hasta {@link Policy#attempts()} veces, solo las bajadas y el resultado, que repetidos no cambian
 * nada. Pedir trabajo no: si se perdió la respuesta, repetirlo tomaría otro; el ciclo vuelve a preguntar solo.
 */
public final class MonolithClient implements Monolith, AutoCloseable {

	/** El tope del monolito para cada archivo ({@code BoundedCopy.MAX_SOURCE_BYTES}). */
	public static final long MAX_FILE_BYTES = 10L * 1024 * 1024;
	/** El plan de corrida llega hasta 256 KiB; el resto de la respuesta es chico. */
	static final long MAX_CLAIM_BYTES = 512 * 1024;
	private static final long MAX_RECEIPT_BYTES = 4 * 1024;
	/**
	 * El monolito acepta un plan de corrida de hasta 500 niveles (el tope de Jackson, {@code RequestLimits.runPlan}) y
	 * acá llega un nivel más adentro. Con menos, ese trabajo no se podría leer ni rechazar.
	 */
	private static final int MAX_NESTING = 501;
	/** Los de {@code ClaimResponse.limits}; con otro, el trabajo se rechaza ({@code Ceiling}). */
	private static final Set<String> LIMITS = Set.of("cpus", "pids", "timeoutSeconds", "memoryMb");
	private static final String PREFIX = "/api/v1/grading/worker";

	public enum FileKind {
		SOURCE("source"), TESTS("tests");

		private final String path;

		FileKind(String path) {
			this.path = path;
		}
	}

	/** {@code REPEATED}: el monolito ya tenía exactamente ese resultado. */
	public enum Receipt {
		SAVED, REPEATED
	}

	/** Plazos y reintentos; {@code backoff} crece de a un tanto por intento. */
	public record Policy(Duration connectTimeout, Duration requestTimeout, Duration downloadTimeout, int attempts,
			Duration backoff) {

		public static final Policy DEFAULT = new Policy(Duration.ofSeconds(5), Duration.ofSeconds(15),
				Duration.ofSeconds(30), 3, Duration.ofMillis(500));
	}

	private interface Call<T> {
		T run() throws MonolithException;
	}

	private final GraderConfig config;
	private final Policy policy;
	private final HttpClient http;
	private final JsonMapper json = JsonMapper.builder(JsonFactory.builder()
					.streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(MAX_NESTING).build())
					.build())
			.enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
			.enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
			.build();

	public MonolithClient(GraderConfig config, Policy policy) {
		this.config = config;
		this.policy = policy;
		HttpClient.Builder builder = HttpClient.newBuilder()
				.version(HttpClient.Version.HTTP_1_1)
				.connectTimeout(policy.connectTimeout())
				.followRedirects(HttpClient.Redirect.NEVER);
		// En claro solo se habla con esta máquina: un proxy se llevaría la credencial afuera.
		if ("http".equals(config.monolithUrl().getScheme())) {
			builder.proxy(HttpClient.Builder.NO_PROXY);
		}
		this.http = builder.build();
	}

	/** Pide trabajo de los perfiles configurados; vacío si no hay. */
	@Override
	public Optional<Job> claim() throws MonolithException {
		List<String> profiles = config.profiles().keySet().stream().map(Profile::key).toList();
		HttpRequest request = request("/claims")
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofByteArray(
						json.writeValueAsBytes(Map.of("workerId", config.workerId(), "profiles", profiles,
								"contract", Job.REASONS_CONTRACT))))
				.build();
		HttpResponse<byte[]> response = send("pedir trabajo", request, policy.requestTimeout(), MAX_CLAIM_BYTES,
				BodySubscribers.ofByteArray());
		if (response.statusCode() == 204) {
			return Optional.empty();
		}
		expectOk("pedir trabajo", response.statusCode());
		return Optional.of(job(response.body()));
	}

	/**
	 * Baja un archivo del trabajo a {@code target}, que no tiene que existir. Si no baja entero y dentro del tope,
	 * no queda nada.
	 */
	@Override
	public void download(Job job, FileKind kind, Path target) throws MonolithException {
		if (Files.exists(target)) {
			throw new IllegalArgumentException("El destino ya existe: " + target);
		}
		String operation = "bajar " + kind.path;
		HttpRequest request = request("/jobs/" + job.jobId() + "/" + kind.path)
				.header("X-Grading-Lease", job.lease().value())
				.GET()
				.build();
		retrying(() -> {
			FileBody file = new FileBody(target);
			boolean complete = false;
			try {
				HttpResponse<Path> response = send(operation, request, policy.downloadTimeout(), MAX_FILE_BYTES, file);
				expectOk(operation, response.statusCode());
				complete = true;
				return target;
			} finally {
				if (!complete) {
					discard(file);
				}
			}
		});
	}

	/** Manda el resultado; repetir el mismo devuelve {@link Receipt#REPEATED}. */
	@Override
	public Receipt submit(Job job, Result result) throws MonolithException {
		HttpRequest request = request("/jobs/" + job.jobId() + "/result")
				.header("X-Grading-Lease", job.lease().value())
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(result)))
				.build();
		return retrying(() -> {
			HttpResponse<byte[]> response = send("mandar el resultado", request, policy.requestTimeout(),
					MAX_RECEIPT_BYTES, BodySubscribers.ofByteArray());
			expectOk("mandar el resultado", response.statusCode());
			JsonNode repeated = parse(response.body()).path("repeated");
			if (!repeated.isBoolean()) {
				throw protocol();
			}
			return repeated.booleanValue() ? Receipt.REPEATED : Receipt.SAVED;
		});
	}

	@Override
	public void close() {
		http.shutdownNow();
	}

	private HttpRequest.Builder request(String path) {
		return HttpRequest.newBuilder(config.monolithUrl().resolve(PREFIX + path))
				.header("Authorization", config.token().authorization());
	}

	/** Solo el cuerpo de un 200 se guarda; el de cualquier otro status se descarta sin mirarlo. */
	private <T> HttpResponse<T> send(String operation, HttpRequest request, Duration timeout, long maxBytes,
			BodySubscriber<T> body) throws MonolithException {
		CappedSubscriber<T> capped = new CappedSubscriber<>(body, maxBytes);
		CompletableFuture<HttpResponse<T>> exchange = http.sendAsync(request,
				info -> info.statusCode() == 200 ? capped : BodySubscribers.replacing(null));
		try {
			// El plazo de HttpRequest termina al llegar los encabezados; este incluye el cuerpo.
			return exchange.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
		} catch (TimeoutException e) {
			exchange.cancel(true);
			throw new MonolithException(Kind.UNAVAILABLE, operation + ": se venció el plazo.");
		} catch (ExecutionException e) {
			if (capped.exceeded()) {
				throw new MonolithException(Kind.TOO_LARGE, operation + ": la respuesta pasa de " + maxBytes + " bytes.");
			}
			throw new MonolithException(Kind.UNAVAILABLE,
					operation + ": falló la conexión (" + e.getCause().getClass().getSimpleName() + ").");
		} catch (InterruptedException e) {
			exchange.cancel(true);
			Thread.currentThread().interrupt();
			throw new MonolithException(Kind.UNAVAILABLE, operation + ": interrumpido.");
		}
	}

	private <T> T retrying(Call<T> call) throws MonolithException {
		for (int attempt = 1;; attempt++) {
			try {
				return call.run();
			} catch (MonolithException e) {
				if (e.kind() != Kind.UNAVAILABLE || attempt >= policy.attempts()) {
					throw e;
				}
				try {
					Thread.sleep(policy.backoff().multipliedBy(attempt));
				} catch (InterruptedException interrupted) {
					Thread.currentThread().interrupt();
					throw e;
				}
			}
		}
	}

	private static void expectOk(String operation, int status) throws MonolithException {
		if (status == 200) {
			return;
		}
		Kind kind = switch (status) {
			case 401 -> Kind.UNAUTHORIZED;
			case 404 -> Kind.NOT_FOUND;
			case 409 -> Kind.CLOSED;
			case 429 -> Kind.UNAVAILABLE;
			default -> status >= 500 ? Kind.UNAVAILABLE : Kind.REFUSED;
		};
		throw new MonolithException(kind, operation + ": el monolito respondió " + status + ".");
	}

	private Job job(byte[] body) throws MonolithException {
		JsonNode node = parse(body);
		JsonNode limits = node.path("limits");
		JsonNode runPlan = node.path("runPlan");
		JsonNode cpus = limits.path("cpus");
		if (!runPlan.isObject() || !cpus.isNumber()) {
			throw protocol();
		}
		try {
			return new Job(UUID.fromString(text(node, "jobId")), new Lease(text(node, "lease")),
					Instant.parse(text(node, "leaseExpiresAt")), text(node, "profile"),
					new Job.Limits(cpus.doubleValue(), integer(limits, "pids"), integer(limits, "timeoutSeconds"),
							integer(limits, "memoryMb"), !LIMITS.containsAll(limits.propertyNames())),
					runPlan, contract(node));
		} catch (IllegalArgumentException | DateTimeParseException e) {
			// Sin la causa: su mensaje puede citar el lease.
			throw protocol();
		}
	}

	/** Un monolito anterior no lo dice, y ante algo que no se entiende se habla como con él. */
	private static int contract(JsonNode claim) {
		JsonNode value = claim.path("contract");
		return value.isInt() && value.intValue() >= Job.REASONS_CONTRACT ? Job.REASONS_CONTRACT : 1;
	}

	private JsonNode parse(byte[] body) throws MonolithException {
		try {
			return json.readTree(body);
		} catch (JacksonException e) {
			throw protocol();
		}
	}

	private static String text(JsonNode node, String field) throws MonolithException {
		JsonNode value = node.path(field);
		if (!value.isString()) {
			throw protocol();
		}
		return value.stringValue();
	}

	private static int integer(JsonNode node, String field) throws MonolithException {
		JsonNode value = node.path(field);
		if (!value.isIntegralNumber() || !value.canConvertToInt()) {
			throw protocol();
		}
		return value.intValue();
	}

	private static MonolithException protocol() {
		return new MonolithException(Kind.PROTOCOL, "La respuesta del monolito no es la del contrato.");
	}

	private static void discard(FileBody file) {
		try {
			file.discard();
		} catch (IOException e) {
			throw new UncheckedIOException("No se pudo borrar una bajada incompleta.", e);
		}
	}
}
