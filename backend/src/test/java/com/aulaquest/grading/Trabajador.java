package com.aulaquest.grading;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Arrays;
import java.util.UUID;
import java.util.stream.Collectors;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * El worker de los tests: habla con el API del worker por HTTP de verdad, con la credencial de
 * {@code application-test.yml}, como lo haría el proceso del worker.
 */
public final class Trabajador {

	public static final String CREDENCIAL = "credencial-del-worker-de-los-tests-no-es-un-secreto";
	public static final String PREFIJO = "/api/v1/grading/worker";
	public static final String LEASE = "X-Grading-Lease";

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final HttpClient http = HttpClient.newHttpClient();
	private final String base;
	private final String cookie;

	public Trabajador(int puerto) {
		this("http://localhost:" + puerto + PREFIJO, null);
	}

	private Trabajador(String base, String cookie) {
		this.base = base;
		this.cookie = cookie;
	}

	/** El mismo worker, mandando además la cookie de sesión de una persona en cada pedido. */
	public Trabajador conCookie(String cookie) {
		return new Trabajador(base, cookie);
	}

	private HttpRequest.Builder nuevo(String ruta) {
		HttpRequest.Builder pedido = HttpRequest.newBuilder(URI.create(base + ruta));
		if (cookie != null) {
			pedido.header("Cookie", cookie);
		}
		return pedido;
	}

	public record Respuesta(int status, String cuerpo, HttpHeaders encabezados) {

		public JsonNode json() {
			return JSON.readTree(cuerpo);
		}

		public String tipo() {
			return json().path("type").asString();
		}
	}

	/** Lo que llegó al bajar un archivo: los bytes que alcanzaron a llegar y, si el pedido se cortó, el error. */
	public record Bajada(int status, long bytes, byte[] primeros, IOException corte, String cuerpo) {
	}

	public Respuesta pedir(String workerId, String... perfiles) {
		String lista = Arrays.stream(perfiles).map(p -> "\"" + p + "\"").collect(Collectors.joining(","));
		return pedirConCuerpo("{\"workerId\":\"" + workerId + "\",\"profiles\":[" + lista + "]}", "Bearer " + CREDENCIAL);
	}

	public Respuesta pedirConCuerpo(String cuerpo, String autorizacion) {
		HttpRequest.Builder pedido = nuevo("/claims")
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(cuerpo));
		if (autorizacion != null) {
			pedido.header("Authorization", autorizacion);
		}
		return enviar(pedido.build());
	}

	/** Pide trabajo y devuelve el que recibió; falla si no recibió ninguno. */
	public Tomado tomar(String workerId, String... perfiles) {
		Respuesta respuesta = pedir(workerId, perfiles);
		if (respuesta.status() != 200) {
			throw new AssertionError("Se esperaba un trabajo y llegó " + respuesta.status() + ": " + respuesta.cuerpo());
		}
		JsonNode json = respuesta.json();
		return new Tomado(UUID.fromString(json.path("jobId").asString()), json.path("lease").asString(), json);
	}

	public record Tomado(UUID jobId, String lease, JsonNode json) {
	}

	public Bajada bajar(UUID jobId, String lease, String archivo) {
		return bajar("/jobs/" + jobId + "/" + archivo, lease, "Bearer " + CREDENCIAL);
	}

	public Bajada bajar(String ruta, String lease, String autorizacion) {
		HttpRequest.Builder pedido = nuevo(ruta).GET();
		if (lease != null) {
			pedido.header(LEASE, lease);
		}
		if (autorizacion != null) {
			pedido.header("Authorization", autorizacion);
		}
		try {
			HttpResponse<InputStream> respuesta = http.send(pedido.build(), HttpResponse.BodyHandlers.ofInputStream());
			byte[] primeros = new byte[0];
			long total = 0;
			IOException corte = null;
			StringBuilder texto = new StringBuilder();
			try (InputStream cuerpo = respuesta.body()) {
				byte[] buffer = new byte[64 * 1024];
				int leidos;
				while ((leidos = cuerpo.read(buffer)) >= 0) {
					if (total == 0 && leidos > 0) {
						primeros = Arrays.copyOf(buffer, Math.min(leidos, 64));
					}
					if (respuesta.statusCode() != 200 && texto.length() < 10_000) {
						texto.append(new String(buffer, 0, leidos, java.nio.charset.StandardCharsets.UTF_8));
					}
					total += leidos;
				}
			} catch (IOException e) {
				corte = e;
			}
			return new Bajada(respuesta.statusCode(), total, primeros, corte, texto.toString());
		} catch (IOException e) {
			return new Bajada(-1, 0, new byte[0], e, "");
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}

	public Respuesta mandar(UUID jobId, String lease, String resultado) {
		return mandar("/jobs/" + jobId + "/result", lease, "Bearer " + CREDENCIAL,
				HttpRequest.BodyPublishers.ofString(resultado));
	}

	public Respuesta mandar(String ruta, String lease, String autorizacion, HttpRequest.BodyPublisher cuerpo) {
		HttpRequest.Builder pedido = nuevo(ruta)
				.header("Content-Type", "application/json")
				.POST(cuerpo);
		if (lease != null) {
			pedido.header(LEASE, lease);
		}
		if (autorizacion != null) {
			pedido.header("Authorization", autorizacion);
		}
		return enviar(pedido.build());
	}

	/** Un resultado {@code COMPLETED} con una suite. */
	public static String completado(String suite, String ganados, String maximo, int aprobadas, int totales) {
		return "{\"outcome\":\"COMPLETED\",\"suites\":[{\"suiteId\":\"" + suite + "\",\"earned\":" + ganados
				+ ",\"max\":" + maximo + ",\"passedTests\":" + aprobadas + ",\"totalTests\":" + totales
				+ "}],\"stdout\":\"ok\",\"stderr\":\"\",\"durationMs\":1234}";
	}

	private Respuesta enviar(HttpRequest pedido) {
		try {
			HttpResponse<String> respuesta = http.send(pedido, HttpResponse.BodyHandlers.ofString());
			return new Respuesta(respuesta.statusCode(), respuesta.body(), respuesta.headers());
		} catch (IOException e) {
			throw new IllegalStateException(e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}
}
