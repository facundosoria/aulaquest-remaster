package com.aulaquest.grader.worker;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.LongSupplier;

import com.aulaquest.grader.archive.ArchiveRejected;
import com.aulaquest.grader.archive.ProjectAssembler;
import com.aulaquest.grader.client.Monolith;
import com.aulaquest.grader.client.MonolithClient.FileKind;
import com.aulaquest.grader.client.MonolithException;
import com.aulaquest.grader.client.MonolithException.Kind;
import com.aulaquest.grader.config.GraderConfig;
import com.aulaquest.grader.config.Profile;
import com.aulaquest.grader.container.ContainerException;
import com.aulaquest.grader.container.ContainerRun;
import com.aulaquest.grader.container.ContainerSpec;
import com.aulaquest.grader.job.Ceiling;
import com.aulaquest.grader.job.Job;
import com.aulaquest.grader.job.Result;

import tools.jackson.databind.JsonNode;

/**
 * Un trabajo tomado, de punta a punta: techo, plan, bajada, archivo, contenedor y resultado. Termina de una de dos
 * formas: resultado mandado, o nada, y entonces vence el lease y el monolito lo vuelve a repartir. Lo que es del
 * trabajo (techo, plan, archivo) se manda {@code REJECTED}; lo que es de la máquina o de la red no manda nada.
 */
public final class JobCycle {

	/** Lo que el monolito suma al tiempo del trabajo para el lease ({@code Lease.MARGIN} en su {@code domain/rules}). */
	static final Duration LEASE_MARGIN = Duration.ofSeconds(150);
	/** El tope del monolito para cada salida, en bytes de UTF-8 ({@code ResultLimits.MAX_OUTPUT_BYTES}). */
	static final int MAX_OUTPUT_BYTES = 64 * 1024;

	/**
	 * {@code DONE}: se mandó el resultado. {@code DISCARDED}: el trabajo ya no es de este worker (404 o 409).
	 * {@code FAILED}: falló la máquina o el monolito. Después de las dos últimas hay que esperar antes de tomar otro:
	 * un 404 que se repite, como el de un proxy que descarta {@code X-Grading-Lease}, vaciaría la cola.
	 */
	public enum End {
		DONE, DISCARDED, FAILED
	}

	private final GraderConfig config;
	private final Monolith monolith;
	private final Containers containers;
	private final Corridor corridor;
	private final WorkFolders folders;
	private final LongSupplier nanos;
	private final PrintStream log;

	public JobCycle(GraderConfig config, Monolith monolith, Containers containers, Corridor corridor,
			WorkFolders folders, LongSupplier nanos, PrintStream log) {
		this.config = config;
		this.monolith = monolith;
		this.containers = containers;
		this.corridor = corridor;
		this.folders = folders;
		this.nanos = nanos;
		this.log = log;
	}

	/** @param claimed cuándo se pidió el trabajo, según {@code nanos}: desde ahí corre el lease */
	public End run(Job job, long claimed, Pause pause) {
		Result result;
		try {
			result = resolve(job);
		} catch (MonolithException e) {
			return lost(job, e);
		} catch (ContainerException e) {
			return abandon(job, e.getMessage(), End.FAILED);
		} catch (IOException e) {
			// Sin el mensaje: puede llevar rutas que eligió el alumno.
			return abandon(job, "falló el disco (" + e.getClass().getSimpleName() + ")", End.FAILED);
		} catch (RuntimeException e) {
			// Un trabajo que rompe algo no se lleva el lugar. Sin el mensaje, que puede citar datos del trabajo.
			return abandon(job, "falla inesperada (" + e.getClass().getName() + where(e) + ")", End.FAILED);
		}
		return send(job, result, claimed, pause);
	}

	/** El resultado, que se arma una sola vez: lo que se reintenta es siempre el mismo (criterio 12). */
	private Result resolve(Job job) throws MonolithException, ContainerException, IOException {
		Optional<String> ceiling = Ceiling.rejection(job, config);
		if (ceiling.isPresent()) {
			return Result.rejected(ceiling.get());
		}
		JsonNode strip = job.runPlan().path("stripComponents");
		if (!strip.isMissingNode() && !(strip.isInt() && strip.intValue() == 1)) {
			return Result.rejected("PLAN_STRIP_COMPONENTS");
		}
		List<String> command;
		try {
			command = corridor.command(job);
		} catch (Corridor.PlanRejected e) {
			return Result.rejected(e.getMessage());
		}
		Path folder = folders.create(job.jobId());
		try {
			Path source = folder.resolve("source.tar");
			Path tests = folder.resolve("tests.tar");
			monolith.download(job, FileKind.SOURCE, source);
			monolith.download(job, FileKind.TESTS, tests);
			ProjectAssembler.Project project;
			try (InputStream code = Files.newInputStream(source); InputStream hidden = Files.newInputStream(tests)) {
				project = ProjectAssembler.assemble(code, hidden, folder.resolve("project"), corridor.code(job));
			} catch (ArchiveRejected e) {
				return Result.rejected(e.reason());
			}
			String image = config.profiles().get(Profile.byKey(job.profile()).orElseThrow()).image();
			ContainerSpec spec = corridor.prepare(job, project,
					new ContainerSpec(job.jobId(), image, job.limits(), command, project.directory()));
			long start = nanos.getAsLong();
			ContainerRun run = containers.run(spec);
			long millis = Duration.ofNanos(nanos.getAsLong() - start).toMillis();
			Result read = corridor.result(job, run);
			// A un monolito anterior no se le manda ningún campo que no conozca: rechazaría el resultado entero.
			List<Result.Suite> suites = job.takesReasons() ? read.suites()
					: read.suites().stream().map(suite -> new Result.Suite(suite.suiteId(), suite.earned(), suite.max(),
							suite.passedTests(), suite.totalTests())).toList();
			return new Result(read.outcome(), read.reason(), suites, fit(read.stdout()), fit(read.stderr()), millis,
					job.takesReasons() ? run.image() : null);
		} finally {
			folders.delete(folder);
		}
	}

	private End send(Job job, Result result, long claimed, Pause pause) {
		Duration lease = Duration.ofSeconds(job.limits().timeoutSeconds()).plus(LEASE_MARGIN);
		Backoff backoff = new Backoff();
		for (boolean first = true;; first = false) {
			try {
				monolith.submit(job, result);
				log.println("grader: trabajo " + job.jobId() + " mandado: " + result.outcome()
						+ (result.reason() == null ? "" : " " + result.reason()) + ".");
				return End.DONE;
			} catch (MonolithException e) {
				// Con el monolito caído se insiste mientras el lease pueda seguir vivo: así no se corre de nuevo.
				if (e.kind() != Kind.UNAVAILABLE || nanos.getAsLong() - claimed >= lease.toNanos()
						|| !pause.await(backoff.next())) {
					return lost(job, e);
				}
				if (first) {
					log.println("grader: trabajo " + job.jobId() + ": no se pudo mandar el resultado, se insiste.");
				}
			}
		}
	}

	/** 404 y 409 dicen que el trabajo ya no es de este worker: no es una falla. */
	private End lost(Job job, MonolithException e) {
		boolean notOurs = e.kind() == Kind.NOT_FOUND || e.kind() == Kind.CLOSED;
		return abandon(job, e.getMessage(), notOurs ? End.DISCARDED : End.FAILED);
	}

	private End abandon(Job job, String why, End end) {
		log.println("grader: trabajo " + job.jobId() + " sin resultado; vuelve a la cola si nadie lo cerró y vence "
				+ "su lease: " + why);
		return end;
	}

	static String where(Throwable failure) {
		StackTraceElement[] trace = failure.getStackTrace();
		return trace.length == 0 ? "" : " en " + trace[0];
	}

	/**
	 * La cola de una salida en 64 KiB de UTF-8. La del contenedor ya viene cortada en bytes, pero cada byte que no es
	 * UTF-8 se volvió un carácter de 3: sin esto el monolito la rechazaría y una salida del alumno terminaría como
	 * falla de infraestructura.
	 */
	static String fit(String output) {
		if (output == null) {
			return null;
		}
		int bytes = 0;
		int start = output.length();
		while (start > 0) {
			int point = output.codePointBefore(start);
			// Una mitad suelta el monolito la guarda como U+FFFD, de 3 bytes.
			int size = point < 0x80 ? 1 : point < 0x800 ? 2 : point < 0x10000 ? 3 : 4;
			if (bytes + size > MAX_OUTPUT_BYTES) {
				break;
			}
			bytes += size;
			start -= Character.charCount(point);
		}
		String tail = output.substring(start);
		// Ida y vuelta: las mitades sueltas salen como un carácter que sí se puede escribir.
		return new String(tail.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
	}
}
