package com.aulaquest.grader.container;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

import com.github.dockerjava.transport.DockerHttpClient;
import com.github.dockerjava.transport.DockerHttpClient.Request;
import com.github.dockerjava.zerodep.ZerodepDockerHttpClient;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Los pedidos al demonio de Docker, solo por un socket local ({@code unix://} o {@code npipe://}), como
 * {@code services/sandbox/grader-agent/src/main/java/ar/edu/utn/frc/tup/p4/agent/run/DockerClients.java:28} y
 * {@code :72-74}. Un socket TCP daría el control de la máquina a quien llegue a él.
 */
public final class DockerApi {

	/** Pide Docker 25 o más. */
	private static final String VERSION = "/v1.44";
	/** El socket de esta máquina; una tubería de otra máquina ({@code npipe:////servidor/...}) no lo es. */
	private static final Pattern LOCAL = Pattern.compile("unix:///[^?#]+|npipe:////\\./pipe/[A-Za-z0-9._-]+");
	private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
	static final Duration CALL_TIMEOUT = Duration.ofSeconds(30);
	private static final JsonMapper JSON = JsonMapper.builder().build();

	/** Un cliente nuevo por pedido: cerrarlo es lo único que suelta un pedido que Docker no contesta. */
	final Supplier<DockerHttpClient> clients;
	final Duration callTimeout;

	DockerApi(Supplier<DockerHttpClient> clients) {
		this(clients, CALL_TIMEOUT);
	}

	/** Con otro plazo por pedido, para que un test no espere 30 s. */
	DockerApi(Supplier<DockerHttpClient> clients, Duration callTimeout) {
		this.clients = clients;
		this.callTimeout = callTimeout;
	}

	/** El socket de {@code DOCKER_HOST}, o el de siempre del sistema. */
	public static DockerApi connect(UnaryOperator<String> environment) throws ContainerException {
		URI host = socket(environment.apply("DOCKER_HOST"), System.getProperty("os.name"));
		return new DockerApi(() -> client(host));
	}

	static DockerHttpClient client(URI host) {
		return new ZerodepDockerHttpClient.Builder()
				.dockerHost(host)
				.maxConnections(1)
				.connectionTimeout(CONNECT_TIMEOUT)
				.responseTimeout(CALL_TIMEOUT)
				.build();
	}

	static URI socket(String configured, String os) throws ContainerException {
		String host = configured == null || configured.isEmpty()
				? os.startsWith("Windows") ? "npipe:////./pipe/docker_engine" : "unix:///var/run/docker.sock"
				: configured;
		String refused = "DOCKER_HOST tiene que ser un socket local (unix:// o npipe://), sin espacios.";
		if (!LOCAL.matcher(host).matches()) {
			throw new ContainerException(refused);
		}
		try {
			return URI.create(host);
		} catch (IllegalArgumentException e) {
			throw new ContainerException(refused, e);
		}
	}

	/**
	 * Lo que la máquina tiene que tener antes de tomar un trabajo: Linux, cgroup v2, los límites que el demonio dice
	 * poder aplicar y cada imagen. El worker no baja imágenes.
	 */
	public void verify(Collection<String> images) throws ContainerException {
		verify(images, 0);
	}

	/**
	 * Además, que la máquina tenga las CPU que el worker puede llegar a pedir: Docker no crea un contenedor con más.
	 *
	 * @param maxCpus el techo de CPU más alto de los perfiles del worker
	 */
	public void verify(Collection<String> images, double maxCpus) throws ContainerException {
		verify(images, maxCpus, () -> {
		});
	}

	/** Algo que hacer con Docker ya visto como aislante, antes de mirar lo demás. */
	@FunctionalInterface
	public interface Step {
		void run() throws ContainerException;
	}

	/**
	 * @param isolated corre cuando Docker tiene cgroup v2 y sus límites, aunque después falte CPU o una imagen
	 */
	public void verify(Collection<String> images, double maxCpus, Step isolated) throws ContainerException {
		JsonNode info = read("info", "/info");
		if (!"linux".equals(info.path("OSType").asString("")) || !"2".equals(info.path("CgroupVersion").asString(""))) {
			throw new ContainerException("Docker tiene que correr contenedores de Linux con cgroup v2.");
		}
		for (String limit : List.of("MemoryLimit", "SwapLimit", "PidsLimit", "CpuCfsQuota")) {
			if (!info.path(limit).asBoolean(false)) {
				throw new ContainerException("Docker no puede aplicar un límite: " + limit + " está apagado.");
			}
		}
		isolated.run();
		if (otherStore(info)) {
			throw new ContainerException("Docker tiene que usar el almacén de imágenes de containerd.");
		}
		if (info.path("NCPU").asDouble(0) < maxCpus) {
			throw new ContainerException("La máquina tiene menos CPU que el techo del worker (max-cpus).");
		}
		for (String image : images) {
			call("imagen " + image, Request.Method.GET, "/images/" + image + "/json", null, 200);
		}
	}

	/** Todos los contenedores, corriendo o no, que llevan esa etiqueta con ese valor. */
	JsonNode containers(String label, String value) throws ContainerException {
		String filters = JSON.writeValueAsString(Map.of("label", List.of(label + "=" + value)));
		return read("list", "/containers/json?all=1&filters=" + URLEncoder.encode(filters, StandardCharsets.UTF_8));
	}

	private JsonNode read(String step, String path) throws ContainerException {
		byte[] answer = call(step, Request.Method.GET, path, null, 200);
		try {
			return JSON.readTree(answer);
		} catch (JacksonException e) {
			throw new ContainerException("Docker contestó algo que no se entiende: " + step + ".", e);
		}
	}

	void create(String name, ObjectNode body) throws ContainerException {
		call("create", Request.Method.POST, "/containers/create?name=" + name, JSON.writeValueAsBytes(body), 201);
	}

	void start(String name) throws ContainerException {
		call("start", Request.Method.POST, "/containers/" + name + "/start", null, 204);
	}

	/** @return la inspección del contenedor, con su {@code State} */
	JsonNode inspect(String name) throws ContainerException {
		JsonNode container = read("inspect", "/containers/" + name + "/json");
		if (!container.path("State").path("Running").isBoolean()) {
			throw new ContainerException("Docker no dijo si el contenedor corre.");
		}
		return container;
	}

	/**
	 * Con el almacén de containerd, el {@code Image} de un contenedor es el digest con el que se fijó la imagen; con
	 * el clásico es el de la configuración, otro número para la misma imagen ({@code PLAN.md} §12). El monolito
	 * compara ese identificador entre corridas, así que se exige el primero.
	 */
	private static boolean otherStore(JsonNode info) {
		for (JsonNode pair : info.path("DriverStatus")) {
			if ("driver-type".equals(pair.path(0).asString(""))
					&& "io.containerd.snapshotter.v1".equals(pair.path(1).asString(""))) {
				return false;
			}
		}
		// El demonio de verdad siempre manda el campo, aunque sea nulo.
		return info.has("DriverStatus");
	}

	/** Un contenedor que terminó justo antes (409) ya está muerto. */
	void kill(String name) throws ContainerException {
		call("kill", Request.Method.POST, "/containers/" + name + "/kill", null, 204, 409);
	}

	/** Lo borra, corriendo o no, con sus volúmenes. Que ya no esté (404) sirve igual. */
	void remove(String name) throws ContainerException {
		call("remove", Request.Method.DELETE, "/containers/" + name + "?force=1&v=1", null, 204, 404);
	}

	/**
	 * La salida que conserva el registro, repartida en sus dos colas. Cada tramo llega con un encabezado de 8 bytes:
	 * el flujo, tres ceros y el largo.
	 *
	 * @return los bytes leídos, sin los encabezados
	 */
	long logs(String name, TailBuffer stdout, TailBuffer stderr) throws ContainerException {
		Request request = request(Request.Method.GET, "/containers/" + name + "/logs?stdout=1&stderr=1", null);
		return bounded("logs", http -> {
			try (DockerHttpClient.Response response = http.execute(request)) {
				expect("logs", response.getStatusCode(), 200);
				return tails(response.getBody(), stdout, stderr);
			}
		});
	}

	private static long tails(InputStream in, TailBuffer stdout, TailBuffer stderr)
			throws IOException, ContainerException {
		byte[] header = new byte[8];
		byte[] chunk = new byte[8192];
		long total = 0;
		for (int read = in.readNBytes(header, 0, 8); read > 0; read = in.readNBytes(header, 0, 8)) {
			if (read < 8) {
				throw new ContainerException("La salida del contenedor llegó cortada.");
			}
			TailBuffer target = header[0] == 2 ? stderr : stdout;
			long left = Integer.toUnsignedLong((header[4] & 0xFF) << 24 | (header[5] & 0xFF) << 16
					| (header[6] & 0xFF) << 8 | header[7] & 0xFF);
			while (left > 0) {
				int size = in.read(chunk, 0, (int) Math.min(left, chunk.length));
				if (size < 0) {
					throw new ContainerException("La salida del contenedor llegó cortada.");
				}
				target.append(chunk, size);
				left -= size;
				total += size;
			}
		}
		return total;
	}

	private byte[] call(String step, Request.Method method, String path, byte[] body, int... accepted)
			throws ContainerException {
		Request request = request(method, path, body);
		return bounded(step, http -> {
			try (DockerHttpClient.Response response = http.execute(request)) {
				expect(step, response.getStatusCode(), accepted);
				return response.getBody().readAllBytes();
			}
		});
	}

	/**
	 * Cada pedido corre en un hilo propio, que nadie interrumpe, con su cliente y con plazo. El transporte no corta
	 * solo ni por una tubería de Windows ni por un socket unix, y en Windows interrumpir al hilo que pide lo deja
	 * esperando para siempre. Al terminar o vencer se cierra el cliente, y eso suelta la conexión y el hilo. La
	 * interrupción de quien llama se le devuelve al terminar el pedido y la ve en su próxima espera.
	 */
	private <T> T bounded(String step, Exchange<T> exchange) throws ContainerException {
		DockerHttpClient client = clients.get();
		FutureTask<T> task = new FutureTask<>(() -> exchange.over(client));
		Thread.ofPlatform().daemon().name("docker-" + step).start(task);
		long deadline = System.nanoTime() + callTimeout.toNanos();
		boolean interrupted = false;
		try {
			while (true) {
				try {
					return task.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
				} catch (InterruptedException e) {
					interrupted = true;
				}
			}
		} catch (TimeoutException e) {
			throw new ContainerException("Docker no contestó a tiempo: " + step + ".", e);
		} catch (ExecutionException e) {
			if (e.getCause() instanceof ContainerException rejected) {
				throw rejected;
			}
			throw new ContainerException("Falló el pedido a Docker: " + step + ".", e.getCause());
		} finally {
			close(client);
			if (interrupted) {
				Thread.currentThread().interrupt();
			}
		}
	}

	private static void close(DockerHttpClient client) throws ContainerException {
		try {
			client.close();
		} catch (IOException e) {
			throw new ContainerException("No se pudo cerrar la conexión con Docker.", e);
		}
	}

	private interface Exchange<T> {
		T over(DockerHttpClient client) throws IOException, ContainerException;
	}

	private static Request request(Request.Method method, String path, byte[] body) {
		Request.Builder request = Request.builder().method(method).path(VERSION + path);
		if (body != null) {
			request.putHeader("Content-Type", "application/json").bodyBytes(body);
		}
		return request.build();
	}

	private static void expect(String step, int status, int... accepted) throws ContainerException {
		for (int expected : accepted) {
			if (status == expected) {
				return;
			}
		}
		throw new ContainerException("Docker rechazó el pedido: " + step + " (" + status + ").");
	}
}
