package com.aulaquest.grader.container;

import java.util.function.Consumer;

import com.github.dockerjava.transport.DockerHttpClient;

/**
 * El demonio de mentira para armar el worker entero fuera de este paquete: la imagen está, no hay contenedores y
 * cada pedido se anota.
 */
public final class PaperDocker {

	private static final String INFO = "{\"OSType\":\"linux\",\"CgroupVersion\":\"%s\",\"NCPU\":%d,"
			+ "\"MemoryLimit\":true,\"SwapLimit\":true,\"PidsLimit\":true,\"CpuCfsQuota\":true}";

	private PaperDocker() {
	}

	/**
	 * @param first qué cgroup dice tener en la primera pregunta
	 * @param later y en las siguientes
	 */
	public static DockerApi api(String first, String later, int cpus, Consumer<String> requests) {
		FakeDocker fake = new FakeDocker();
		fake.on("info", answer(first, cpus), answer(later, cpus));
		fake.on("inspect", 200, "[]");
		DockerHttpClient noted = new DockerHttpClient() {
			@Override
			public Response execute(Request request) {
				requests.accept("docker: " + request.method() + " " + request.path());
				return fake.execute(request);
			}

			@Override
			public void close() {
			}
		};
		return new DockerApi(() -> noted);
	}

	private static FakeDocker.Answer answer(String cgroup, int cpus) {
		return new FakeDocker.Answer(200, String.format(INFO, cgroup, cpus).getBytes(java.nio.charset.StandardCharsets.UTF_8));
	}
}
