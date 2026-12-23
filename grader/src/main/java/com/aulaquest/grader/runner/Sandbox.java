package com.aulaquest.grader.runner;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Los procesos de verdad, dentro del contenedor. */
final class Sandbox implements Runner.Host {

	/** Lo que se conserva del final de la salida de cada proceso. */
	private static final int OUTPUT_BYTES = 16 * 1024;
	/** Lo que se espera a que mueran los procesos y a que el worker borre las pruebas. */
	private static final Duration KILL_LIMIT = Duration.ofSeconds(5);
	private static final Duration REMOVAL_LIMIT = Duration.ofSeconds(30);

	private final Duration removalLimit;

	Sandbox() {
		this(REMOVAL_LIMIT);
	}

	Sandbox(Duration removalLimit) {
		this.removalLimit = removalLimit;
	}

	static boolean isContainer() {
		// Con el init de Docker como proceso 1, el corredor es su hijo directo.
		return Files.exists(Path.of("/.dockerenv"))
				&& ProcessHandle.current().parent().map(parent -> parent.pid() == 1).orElse(false);
	}

	@Override
	public Runner.Ran run(List<String> command, Path directory, Duration timeout)
			throws IOException, InterruptedException {
		Process process = builder(command, directory).start();
		process.getOutputStream().close();
		// Sin memoria, que el kernel elija a este proceso y sus hijos antes que al corredor, que es quien lo anota.
		// El proceso puede volver a bajarlo (mismo usuario): inclina al kernel, no es una garantía.
		try {
			Files.writeString(Path.of("/proc/" + process.pid() + "/oom_score_adj"), "1000");
		} catch (IOException e) {
			// Ya terminó.
		}
		byte[] tail = new byte[OUTPUT_BYTES];
		int[] length = new int[1];
		Thread reader = Thread.ofPlatform().daemon().start(() -> drain(process.getInputStream(), tail, length));
		boolean finished = process.waitFor(timeout.toNanos(), TimeUnit.NANOSECONDS);
		// Con el proceso, todo lo que haya dejado andando: ocuparía procesos, memoria y CPU de la suite siguiente.
		killOthers();
		int exit = process.waitFor();
		reader.join(KILL_LIMIT);
		synchronized (tail) {
			return new Runner.Ran(finished ? exit : null, new String(tail, 0, length[0], UTF_8));
		}
	}

	/** Sin ninguna variable de entorno, y con las dos salidas juntas. */
	static ProcessBuilder builder(List<String> command, Path directory) {
		ProcessBuilder builder = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true);
		builder.environment().clear();
		return builder;
	}

	private static void drain(InputStream in, byte[] tail, int[] length) {
		byte[] chunk = new byte[4096];
		try (in) {
			for (int read = in.read(chunk); read >= 0; read = in.read(chunk)) {
				synchronized (tail) {
					int overflow = Math.max(0, length[0] + read - tail.length);
					System.arraycopy(tail, overflow, tail, 0, length[0] - overflow);
					length[0] -= overflow;
					System.arraycopy(chunk, 0, tail, length[0], read);
					length[0] += read;
				}
			}
		} catch (IOException e) {
			// Se queda con lo leído.
		}
	}

	/** Todos menos el init y el corredor. Si no se puede, el corredor muere: no hay informe en el que confiar. */
	private static void killOthers() throws InterruptedException {
		long self = ProcessHandle.current().pid();
		long deadline = System.nanoTime() + KILL_LIMIT.toNanos();
		while (true) {
			List<ProcessHandle> others = ProcessHandle.allProcesses()
					.filter(process -> process.pid() != self && process.pid() != 1 && process.isAlive()).toList();
			if (others.isEmpty()) {
				return;
			}
			if (System.nanoTime() > deadline) {
				throw new IllegalStateException("Quedan procesos que no se pueden matar.");
			}
			others.forEach(ProcessHandle::destroyForcibly);
			Thread.sleep(10);
		}
	}

	@Override
	public long oomKills() throws IOException {
		for (String line : Files.readAllLines(Path.of("/sys/fs/cgroup/memory.events"))) {
			if (line.startsWith("oom_kill ")) {
				return Long.parseLong(line.substring("oom_kill ".length()));
			}
		}
		throw new IOException("Sin el contador de memoria del cgroup.");
	}

	@Override
	public void awaitRemoval(List<Path> files) throws IOException, InterruptedException {
		long deadline = System.nanoTime() + removalLimit.toNanos();
		while (!files.stream().allMatch(Files::notExists)) {
			if (System.nanoTime() > deadline) {
				throw new IOException("Las pruebas siguen en el proyecto: no se corre nada.");
			}
			Thread.sleep(50);
		}
	}
}
