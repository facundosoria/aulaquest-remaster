package com.aulaquest.grader.worker;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import com.aulaquest.grader.archive.Tars;
import com.aulaquest.grader.client.Monolith;
import com.aulaquest.grader.client.MonolithClient.FileKind;
import com.aulaquest.grader.client.MonolithClient.Receipt;
import com.aulaquest.grader.client.MonolithException;
import com.aulaquest.grader.client.MonolithException.Kind;
import com.aulaquest.grader.config.Configs;
import com.aulaquest.grader.config.GraderConfig;
import com.aulaquest.grader.container.ContainerRun;
import com.aulaquest.grader.container.ContainerSpec;
import com.aulaquest.grader.job.Job;
import com.aulaquest.grader.job.Lease;
import com.aulaquest.grader.job.Result;

import tools.jackson.databind.json.JsonMapper;

/** Un monolito y un Docker de mentira alrededor de un ciclo de verdad, con carpetas de verdad. */
public final class World implements Monolith {

	public static final String LEASE = "lease-de-prueba-" + "z".repeat(27);
	public static final String STUDENT_CODE = "class CodigoDelAlumno {}";

	private final ByteArrayOutputStream output = new ByteArrayOutputStream();
	public final PrintStream log = new PrintStream(output, true, StandardCharsets.UTF_8);
	public final Path temporary;
	public final GraderConfig config;
	public final WorkFolders folders;

	/** Lo que contesta cada pedido de trabajo, en orden; vacía es 204. Un {@code Job} o un {@code Kind}. */
	public final Deque<Object> claims = new ArrayDeque<>();
	/** Lo que contesta cada envío; vacía es guardado. */
	public final Deque<Kind> submissions = new ArrayDeque<>();
	public final List<Result> submitted = new CopyOnWriteArrayList<>();
	public final List<FileKind> downloads = new CopyOnWriteArrayList<>();
	public final List<ContainerSpec> ran = new CopyOnWriteArrayList<>();
	public volatile int claimed;
	public volatile Kind downloadFails;
	public volatile byte[] source = Tars.of("src/Main.java", STUDENT_CODE);
	public volatile long nanos;

	public World(Path temporary) {
		this.temporary = temporary;
		try {
			this.config = Configs.against(Files.createTempDirectory(temporary, "config"), "http://localhost");
			this.folders = WorkFolders.open(temporary, config.workerId(), log);
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	public String log() {
		return output.toString(StandardCharsets.UTF_8);
	}

	/** Las carpetas de trabajo que hay ahora. */
	public long folders() {
		try (var paths = Files.list(temporary.resolve("aulaquest-grader-" + config.workerId() + "-jobs"))) {
			return paths.filter(Files::isDirectory).count();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	public static Job job() {
		return job(new Job.Limits(1, 32, 60, 256), "{\"stripComponents\":1}");
	}

	public static Job job(Job.Limits limits, String plan) {
		return new Job(UUID.randomUUID(), new Lease(LEASE), Instant.EPOCH, "java21-junit", limits,
				new JsonMapper().readTree(plan));
	}

	public static Result completed(String stdout) {
		return new Result(Result.Outcome.COMPLETED, null, List.of(), stdout, "", 0);
	}

	public static Corridor corridor(Result result) {
		return new Corridor() {
			@Override
			public List<String> command(Job job) {
				return List.of("corredor");
			}

			@Override
			public Result result(Job job, ContainerRun run) {
				return result;
			}
		};
	}

	public static ContainerRun exited() {
		return new ContainerRun(ContainerRun.Ending.EXITED, 0, "", "", false, 0);
	}

	public JobCycle cycle(Containers containers, Corridor corridor) {
		return new JobCycle(config, this, containers, corridor, folders, () -> nanos, log);
	}

	public JobCycle cycle() {
		return cycle(spec -> {
			ran.add(spec);
			return exited();
		}, corridor(completed("bien")));
	}

	@Override
	public synchronized Optional<Job> claim() throws MonolithException {
		claimed++;
		Object next = claims.poll();
		if (next instanceof Kind kind) {
			throw new MonolithException(kind, "pedir trabajo: " + kind);
		}
		return Optional.ofNullable((Job) next);
	}

	@Override
	public void download(Job job, FileKind kind, Path target) throws MonolithException {
		downloads.add(kind);
		if (downloadFails != null) {
			throw new MonolithException(downloadFails, "bajar: " + downloadFails);
		}
		try {
			Files.write(target, kind == FileKind.SOURCE ? source : Tars.of("tests/MainTest.java", "class MainTest {}"));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	@Override
	public synchronized Receipt submit(Job job, Result result) throws MonolithException {
		submitted.add(result);
		Kind kind = submissions.poll();
		if (kind != null) {
			throw new MonolithException(kind, "mandar: " + kind);
		}
		return Receipt.SAVED;
	}
}
