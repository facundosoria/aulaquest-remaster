package com.aulaquest.grader.worker;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;

/**
 * La imagen de {@code images/java21-junit}, construida desde las fuentes con el {@code docker} de la máquina. No se
 * publica: queda en el almacén local, y para nombrarla por digest hace falta el almacén de imágenes de containerd
 * (el que trae Docker 29 en una instalación nueva).
 */
final class JavaImage {

	private static final String NAME = "aulaquest-grader/java21-junit";

	private JavaImage() {
	}

	/** @return {@code nombre@sha256:...}, como la pide la configuración del worker */
	static String build() throws IOException, InterruptedException {
		Process docker = new ProcessBuilder("docker", "build", "--quiet", "--provenance=false", "--file",
				"images/java21-junit/Dockerfile", "--tag", NAME + ":it", ".").redirectErrorStream(true).start();
		String output = new String(docker.getInputStream().readAllBytes(), UTF_8).strip();
		if (docker.waitFor() != 0) {
			throw new IOException("docker build falló:\n" + output);
		}
		return NAME + "@" + output.substring(output.lastIndexOf('\n') + 1);
	}
}
