package com.aulaquest.grader.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/** Arma archivos de configuración válidos, para que cada test cambie una sola cosa. */
public final class Configs {

	/** Armada en el test: no es una credencial de nada. */
	public static final String TOKEN = "credencial-de-prueba-" + "x".repeat(30);
	public static final String IMAGE = "registry.example:5000/aula/runner-java21:1@sha256:" + "a".repeat(64);

	private Configs() {
	}

	public static Map<String, String> valid() {
		Map<String, String> values = new LinkedHashMap<>();
		values.put("monolith.url", "https://aulaquest.example");
		values.put("worker.id", "grader-1");
		values.put("profile.java21-junit.image", IMAGE);
		values.put("profile.java21-junit.max-cpus", "2");
		values.put("profile.java21-junit.max-pids", "512");
		values.put("profile.java21-junit.max-memory-mb", "1024");
		values.put("profile.java21-junit.max-timeout-seconds", "120");
		return values;
	}

	public static Path write(Path dir, Map<String, String> values) throws IOException {
		String text = values.entrySet().stream()
				.map(entry -> entry.getKey() + "=" + entry.getValue())
				.collect(Collectors.joining("\n"));
		return Files.writeString(Files.createTempFile(dir, "grader", ".properties"), text);
	}

	/** La configuración válida apuntando a un monolito de mentira, con la credencial en la variable. */
	public static GraderConfig against(Path dir, String url) throws IOException, ConfigException {
		Map<String, String> values = valid();
		values.put("monolith.url", url);
		return GraderConfig.load(write(dir, values), name -> TOKEN);
	}
}
