package com.aulaquest.grader.worker;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeUnit;

import tools.jackson.databind.json.JsonMapper;

/**
 * La imagen de {@code images/java21-junit}, construida desde las fuentes con el {@code docker} de la máquina. No se
 * publica: queda en el almacén local, y para nombrarla por digest hace falta el almacén de imágenes de containerd
 * (el que trae Docker 29 en una instalación nueva). La etiqueta es propia de cada copia del repo, para que dos
 * corridas en dos carpetas no se la muevan; la imagen que deja de tener la etiqueta se borra.
 */
public final class JavaImage {

	private static final String NAME = "aulaquest-grader/java21-junit";
	private static final Duration BUILD_LIMIT = Duration.ofMinutes(10);

	private static String built;

	private JavaImage() {
	}

	/** @return {@code nombre@sha256:...}, como la pide la configuración del worker. Se construye una vez. */
	public static synchronized String build() throws IOException, InterruptedException {
		if (built != null) {
			return built;
		}
		String tag = NAME + ":it-" + worktree();
		String previous = docker("image", "inspect", "--format", "{{.Id}}", tag).output();
		Path metadata = Files.createTempFile("imagen", ".json");
		try {
			Ran build = docker("build", "--provenance=false", "--metadata-file", metadata.toString(), "--file",
					"images/java21-junit/Dockerfile", "--tag", tag, ".");
			if (build.exit() != 0) {
				throw new IOException("docker build falló:\n" + build.output());
			}
			// El digest de la imagen, no lo que imprime --quiet: según la versión de buildx es el de la configuración.
			String digest = JsonMapper.builder().build().readTree(Files.readString(metadata))
					.path("containerimage.digest").asString("");
			if (!digest.startsWith("sha256:")) {
				throw new IOException("docker build no dijo el digest de la imagen.");
			}
			if (previous.startsWith("sha256:") && !previous.equals(digest)) {
				// Si otra copia la tiene etiquetada, Docker no la borra y queda.
				docker("image", "rm", previous);
			}
			built = NAME + "@" + digest;
			return built;
		} finally {
			Files.delete(metadata);
		}
	}

	private static String worktree() {
		try {
			byte[] hash = MessageDigest.getInstance("SHA-256")
					.digest(Path.of("").toAbsolutePath().toString().getBytes(UTF_8));
			return HexFormat.of().formatHex(hash, 0, 6);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private record Ran(int exit, String output) {
	}

	/** La salida va a un archivo: así el plazo corta también a un {@code docker} colgado. */
	private static Ran docker(String... arguments) throws IOException, InterruptedException {
		List<String> command = new ArrayList<>(List.of("docker"));
		command.addAll(List.of(arguments));
		Path output = Files.createTempFile("docker", ".log");
		try {
			Process process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(output.toFile())
					.start();
			if (!process.waitFor(BUILD_LIMIT.toSeconds(), TimeUnit.SECONDS)) {
				process.descendants().forEach(ProcessHandle::destroyForcibly);
				process.destroyForcibly();
				throw new IOException("docker " + arguments[0] + " no terminó en " + BUILD_LIMIT.toMinutes() + " minutos.");
			}
			return new Ran(process.exitValue(), new String(Files.readAllBytes(output), UTF_8).strip());
		} finally {
			Files.deleteIfExists(output);
		}
	}
}
