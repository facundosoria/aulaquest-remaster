package com.aulaquest.grader.container;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import com.aulaquest.grader.container.ContainerRun.Ending;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Corre un contenedor nuevo y siempre lo borra: crear, arrancar, esperar hasta el plazo, matar si hace falta, leer la
 * salida y borrar ({@code services/sandbox/grader-agent/src/main/java/ar/edu/utn/frc/tup/p4/agent/run/RunnerContainer.java},
 * {@code :145-163} y {@code :246-260}). Sirve a varios hilos a la vez.
 */
public final class ContainerRunner {

	/** Lo que se suma al tiempo del trabajo: 20 s para arrancar y compilar y 10 de margen ({@code :32-34}). */
	static final Duration ALLOWANCE = Duration.ofSeconds(30);
	/** Lo más que se guarda de cada salida ({@code :36}). */
	static final int EVIDENCE_BYTES = 64 * 1024;

	/** De qué worker es cada contenedor ({@code worker.id}): el barrido borra solo los suyos. */
	static final String OWNER_LABEL = "com.aulaquest.grader.worker";

	private static final Duration POLL = Duration.ofMillis(100);
	/** La forma que acepta el monolito. */
	private static final Pattern IMAGE_ID = Pattern.compile("sha256:[0-9a-f]{64}");
	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final DockerApi docker;
	final Duration allowance;
	private final PrintStream warnings;
	/** Los contenedores de las corridas en curso: el barrido no los toca. */
	private final Set<String> active = ConcurrentHashMap.newKeySet();
	private String owner;

	public ContainerRunner(DockerApi docker, PrintStream warnings) {
		this(docker, ALLOWANCE, warnings);
	}

	/** El de un worker: marca sus contenedores y puede barrer los que le quedaron. */
	public ContainerRunner(DockerApi docker, String owner, PrintStream warnings) {
		this(docker, ALLOWANCE, warnings);
		this.owner = owner;
	}

	/** Con otro margen, para que un test llegue pronto al plazo. */
	ContainerRunner(DockerApi docker, Duration allowance, PrintStream warnings) {
		this.docker = docker;
		this.allowance = allowance;
		this.warnings = warnings;
	}

	/**
	 * El contenedor ya no está cuando esto vuelve o lanza.
	 *
	 * @throws ContainerException falló Docker, o se interrumpió la espera
	 */
	public ContainerRun run(ContainerSpec spec) throws ContainerException {
		String name = "grader-" + spec.jobId().toString().substring(0, 8) + "-"
				+ UUID.randomUUID().toString().substring(0, 8);
		ObjectNode body = spec.body(JSON);
		if (owner != null) {
			body.withObjectProperty("Labels").put(OWNER_LABEL, owner);
		}
		active.add(name);
		try {
			docker.create(name, body);
			docker.start(name);
			Duration deadline = Duration.ofSeconds(spec.limits().timeoutSeconds()).plus(allowance);
			return await(name, spec, System.nanoTime() + deadline.toNanos());
		} finally {
			// Se borra por nombre, aunque la creación haya fallado a medias o nos hayan interrumpido.
			try {
				docker.remove(name);
			} catch (ContainerException e) {
				warnings.println("grader: no se pudo borrar el contenedor " + name + "; puede seguir ahí.");
			}
			active.remove(name);
		}
	}

	/**
	 * Borra los contenedores de este worker que no son de una corrida en curso, también los que siguen corriendo: el
	 * plazo vive solo acá, así que uno que quedó de un proceso muerto no lo corta nadie más. El viejo borraba solo los
	 * detenidos ({@code .../agent/run/OrphanSweep.java:29-32}). El que no se puede borrar se avisa y queda para el
	 * barrido siguiente: no frena a los demás.
	 *
	 * @throws ContainerException no se pudo pedir la lista
	 */
	public void sweep() throws ContainerException {
		if (owner == null) {
			throw new IllegalStateException("Sin dueño no hay contenedores propios que barrer.");
		}
		for (JsonNode container : docker.containers(OWNER_LABEL, owner)) {
			String id = container.path("Id").asString("");
			String name = container.path("Names").path(0).asString("").replaceFirst("^/", "");
			// La etiqueta se vuelve a mirar: no se borra nada porque el filtro haya traído de más.
			if (owner.equals(container.path("Labels").path(OWNER_LABEL).asString("")) && !active.contains(name)) {
				warnings.println("grader: se borra un contenedor que quedó: " + name + ".");
				try {
					docker.remove(id);
				} catch (ContainerException e) {
					warnings.println("grader: no se pudo borrar el contenedor " + name + ": " + e.getMessage());
				}
			}
		}
	}

	private ContainerRun await(String name, ContainerSpec spec, long deadline) throws ContainerException {
		int bytes = spec.stdoutBytes();
		boolean hiding = !spec.hidden().isEmpty();
		JsonNode container = docker.inspect(name);
		String image = image(container);
		JsonNode state = container.path("State");
		while (state.path("Running").asBoolean()) {
			long left = deadline - System.nanoTime();
			if (left <= 0) {
				docker.kill(name);
				return collect(name, bytes, Ending.TIMED_OUT, -1, image);
			}
			if (hiding && compiled(name)) {
				remove(spec.hidden());
				hiding = false;
			}
			try {
				Thread.sleep(Duration.ofNanos(Math.min(left, POLL.toNanos())));
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new ContainerException("Se interrumpió la espera del contenedor.", e);
			}
			state = docker.inspect(name).path("State");
		}
		if (!state.path("ExitCode").isInt()) {
			throw new ContainerException("Docker no dijo cómo terminó el contenedor.");
		}
		int exitCode = state.path("ExitCode").asInt();
		// La salida 0 gana: el corredor sobrevive a que una suite se quede sin memoria y deja sus resultados (:253-255).
		boolean outOfMemory = exitCode != 0 && state.path("OOMKilled").asBoolean(false);
		return collect(name, bytes, outOfMemory ? Ending.OOM_KILLED : Ending.EXITED, exitCode, image);
	}

	/** La del contenedor y no la de la configuración: una etiqueta puede haber cambiado de imagen. */
	private static String image(JsonNode container) {
		String image = container.path("Image").asString("");
		return IMAGE_ID.matcher(image).matches() ? image : null;
	}

	/** Antes de esa línea no corrió código del alumno: nadie más pudo escribirla. */
	private boolean compiled(String name) throws ContainerException {
		TailBuffer stdout = new TailBuffer(EVIDENCE_BYTES);
		docker.logs(name, stdout, new TailBuffer(1));
		return stdout.text().contains(ContainerSpec.COMPILED + "\n");
	}

	private static void remove(List<Path> files) throws ContainerException {
		try {
			for (Path file : files) {
				Files.deleteIfExists(file);
			}
		} catch (IOException e) {
			throw new ContainerException("No se pudieron sacar las pruebas del proyecto.", e);
		}
	}

	private ContainerRun collect(String name, int bytesOfStdout, Ending ending, int exitCode, String image)
			throws ContainerException {
		TailBuffer stdout = new TailBuffer(bytesOfStdout);
		TailBuffer stderr = new TailBuffer(EVIDENCE_BYTES);
		long bytes = docker.logs(name, stdout, stderr);
		return new ContainerRun(ending, exitCode, stdout.text(), stderr.text(),
				stdout.truncated() || stderr.truncated(), bytes, image);
	}
}
