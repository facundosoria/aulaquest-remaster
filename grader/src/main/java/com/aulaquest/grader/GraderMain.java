package com.aulaquest.grader;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.ToIntFunction;
import java.util.function.UnaryOperator;

import com.aulaquest.grader.client.MonolithClient;
import com.aulaquest.grader.config.ConfigException;
import com.aulaquest.grader.config.GraderConfig;
import com.aulaquest.grader.config.Profile;
import com.aulaquest.grader.config.ProfileSettings;
import com.aulaquest.grader.container.ContainerException;
import com.aulaquest.grader.container.ContainerRunner;
import com.aulaquest.grader.container.DockerApi;
import com.aulaquest.grader.worker.Corridor;
import com.aulaquest.grader.worker.JobCycle;
import com.aulaquest.grader.worker.WorkFolders;
import com.aulaquest.grader.worker.Worker;

/**
 * El arranque del worker: un argumento, el archivo de configuración. Con una configuración que no vale, sin Docker,
 * sin cgroup v2 o sin la imagen no arranca (criterio 29). Antes de pedir trabajo borra lo que quedó de una vida
 * anterior.
 */
public final class GraderMain {

	private GraderMain() {
	}

	public static void main(String[] args) {
		System.exit(run(args, System::getenv, System.out, System.err,
				config -> serve(config, corridor(), System::getenv, System.out, System.err)));
	}

	/**
	 * Vacío a propósito: {@code worker.JavaCorridor} ya lee resultados, pero no se enchufa hasta cerrar la lista
	 * "Antes de habilitar el worker" ({@code docs/specs/grading/tareas.md}).
	 */
	private static Optional<Corridor> corridor() {
		return Optional.empty();
	}

	/** Solo revisa la configuración. */
	static int run(String[] args, UnaryOperator<String> environment, PrintStream out, PrintStream err) {
		return run(args, environment, out, err, config -> 0);
	}

	static int run(String[] args, UnaryOperator<String> environment, PrintStream out, PrintStream err,
			ToIntFunction<GraderConfig> service) {
		if (args.length != 1) {
			err.println("Uso: grader <archivo de configuración>");
			return 2;
		}
		try {
			GraderConfig config = GraderConfig.load(Path.of(args[0]), environment);
			out.println("Configuración válida: " + config);
			return service.applyAsInt(config);
		} catch (ConfigException e) {
			err.println("El worker no arranca: " + e.getMessage());
			return 1;
		} catch (InvalidPathException e) {
			err.println("El worker no arranca: la ruta de la configuración no es válida.");
			return 1;
		}
	}

	/** De dónde sale el cliente de Docker: el socket local, o uno de mentira en un test. */
	@FunctionalInterface
	interface Daemon {
		DockerApi connect() throws ContainerException;
	}

	/** Comprueba la máquina, barre y trabaja hasta que el proceso recibe la señal de apagado. */
	static int serve(GraderConfig config, Optional<Corridor> corridor, UnaryOperator<String> environment,
			PrintStream out, PrintStream err) {
		return serve(config, corridor, () -> DockerApi.connect(environment), Worker.Timing.DEFAULT, out, err);
	}

	static int serve(GraderConfig config, Optional<Corridor> corridor, Daemon daemon, Worker.Timing timing,
			PrintStream out, PrintStream err) {
		if (!config.profiles().keySet().equals(Set.of(Profile.JAVA21_JUNIT))) {
			err.println("El worker no arranca: solo sabe correr " + Profile.JAVA21_JUNIT.key() + ".");
			return 1;
		}
		List<String> images = config.profiles().values().stream().map(ProfileSettings::image).toList();
		double maxCpus = config.profiles().values().stream().mapToDouble(ProfileSettings::maxCpus).max().orElseThrow();
		Path temporary = Path.of(System.getProperty("java.io.tmpdir"));
		try (WorkFolders folders = WorkFolders.open(temporary, config.workerId(), err);
				MonolithClient monolith = new MonolithClient(config, MonolithClient.Policy.DEFAULT)) {
			DockerApi docker = daemon.connect();
			ContainerRunner containers = new ContainerRunner(docker, config.workerId(), err);
			Worker.Machine machine = new Worker.Machine() {
				@Override
				public void check() throws ContainerException, IOException {
					docker.verify(images, maxCpus);
					folders.check();
				}

				@Override
				public void sweep() throws ContainerException {
					containers.sweep();
				}
			};
			// Se barre antes de mirar lo demás: con la imagen o el disco faltando, el servicio se reinicia en ciclo y lo
			// que dejó el proceso anterior seguiría corriendo sin plazo.
			docker.verify(images, maxCpus, machine::sweep);
			folders.check();
			if (corridor.isEmpty()) {
				// Tomar un trabajo sin con qué correrlo le gastaría sus dos intentos.
				err.println("El worker no pide trabajos: el corredor de Java todavía no está habilitado.");
				return 1;
			}
			JobCycle cycle = new JobCycle(config, monolith, containers::run, corridor.get(), folders, System::nanoTime,
					out);
			Worker worker = new Worker(monolith, machine, cycle, timing, System::nanoTime, out);
			Runtime.getRuntime().addShutdownHook(new Thread(worker::stop, "apagado"));
			out.println("grader: listo, con " + Worker.SLOTS + " lugares.");
			return worker.run() ? 0 : 1;
		} catch (ContainerException | IOException e) {
			err.println("El worker no arranca: " + e.getMessage());
			return 1;
		}
	}
}
