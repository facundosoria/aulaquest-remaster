package com.aulaquest.grader.container;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

import com.github.dockerjava.transport.DockerHttpClient;
import com.github.dockerjava.transport.DockerHttpClient.Request;
import com.github.dockerjava.zerodep.ZerodepDockerHttpClient;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import tools.jackson.databind.json.JsonMapper;

/**
 * Antes de la primera prueba con Docker: baja las imágenes y crea un contenedor de cada una. Después de bajar una
 * imagen grande, el primer {@code create} puede tardar más de 20 s (medido: hasta 25) y en ese rato Docker atiende
 * tarde todo lo demás; con las clases a la vez, eso caía sobre las pruebas que miran el tiempo. Lo registra JUnit
 * solo en failsafe ({@code pom.xml}); las clases que llegan juntas esperan acá a la primera.
 */
public final class PreparaDocker implements BeforeAllCallback {

	private static final List<String> IMAGES = List.of(Orphans.IMAGE,
			// La de CorredorIT.
			"eclipse-temurin@sha256:a23dfdaf46f0fed2a5332565fe504fc02cfe0149ca68f6a58722ab96020cf68d");

	private static boolean done;

	@Override
	public void beforeAll(ExtensionContext context) throws Exception {
		once();
	}

	private static synchronized void once() throws IOException, ContainerException {
		if (done) {
			return;
		}
		try (DockerHttpClient docker = new ZerodepDockerHttpClient.Builder()
				.dockerHost(DockerApi.socket(System.getenv("DOCKER_HOST"), System.getProperty("os.name")))
				.responseTimeout(Duration.ofMinutes(8))
				.build()) {
			for (String image : IMAGES) {
				if (status(docker, "/images/" + image + "/json") != 200) {
					String[] parts = image.split("@");
					call(docker, Request.Method.POST, "/images/create?fromImage=" + parts[0] + "&tag=" + parts[1], 200);
					call(docker, Request.Method.GET, "/images/" + image + "/json", 200);
				}
			}
			for (String image : IMAGES) {
				warmUp(docker, image);
			}
		}
		done = true;
	}

	/** Un contenedor de ida y vuelta, para que la demora del primero no caiga sobre una prueba. */
	static void warmUp(DockerHttpClient docker, String image) throws IOException {
		byte[] body = JsonMapper.builder().build().writeValueAsBytes(java.util.Map.of("Image", image,
				"Cmd", List.of("true"), "NetworkDisabled", true));
		Request create = Request.builder().method(Request.Method.POST).path("/v1.44/containers/create")
				.putHeader("Content-Type", "application/json").body(new java.io.ByteArrayInputStream(body)).build();
		String id;
		try (var response = docker.execute(create)) {
			if (response.getStatusCode() != 201) {
				throw new IOException("Docker no creó el contenedor de prueba: " + response.getStatusCode());
			}
			id = JsonMapper.builder().build().readTree(response.getBody().readAllBytes()).path("Id").asString();
		}
		try {
			call(docker, Request.Method.POST, "/containers/" + id + "/start", 204);
			call(docker, Request.Method.POST, "/containers/" + id + "/wait", 200);
		} finally {
			call(docker, Request.Method.DELETE, "/containers/" + id + "?force=1&v=1", 204);
		}
	}

	private static int status(DockerHttpClient docker, String path) throws IOException {
		try (var response = docker.execute(Request.builder().method(Request.Method.GET).path("/v1.44" + path)
				.build())) {
			return response.getStatusCode();
		}
	}

	private static void call(DockerHttpClient docker, Request.Method method, String path, int expected)
			throws IOException {
		try (var response = docker.execute(Request.builder().method(method).path("/v1.44" + path).build())) {
			response.getBody().readAllBytes();
			if (response.getStatusCode() != expected) {
				throw new IOException("Docker contestó " + response.getStatusCode() + " a " + path);
			}
		}
	}
}
