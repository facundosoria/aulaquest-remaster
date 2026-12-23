package com.aulaquest.grader.worker;

import static com.aulaquest.grader.worker.World.completed;
import static com.aulaquest.grader.worker.World.corridor;
import static com.aulaquest.grader.worker.World.exited;
import static com.aulaquest.grader.worker.World.job;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import com.aulaquest.grader.archive.Tars;
import com.aulaquest.grader.client.MonolithException.Kind;
import com.aulaquest.grader.config.Configs;
import com.aulaquest.grader.container.ContainerException;
import com.aulaquest.grader.container.ContainerRun;
import com.aulaquest.grader.job.Job;
import com.aulaquest.grader.job.Result;
import com.aulaquest.grader.worker.JobCycle.End;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class JobCycleTest {

	@TempDir
	Path dir;

	private World world;
	private final List<Duration> waits = new ArrayList<>();

	@BeforeEach
	void open() {
		world = new World(dir);
	}

	/** En todos los caminos: la carpeta del trabajo se borra y el log no lleva secretos ni el código. */
	@AfterEach
	void nothing_left_and_nothing_told() throws Exception {
		assertThat(world.folders()).as("carpetas de trabajo").isZero();
		assertThat(world.log()).doesNotContain(World.LEASE, Configs.TOKEN, "CodigoDelAlumno", "MainTest");
		world.folders.close();
	}

	private boolean record(Duration time) {
		waits.add(time);
		world.nanos += time.toNanos();
		return true;
	}

	private End run(JobCycle cycle, Job job) {
		return cycle.run(job, world.nanos, this::record);
	}

	@Test
	void corre_el_proyecto_en_la_imagen_del_perfil_y_manda_el_resultado() {
		List<String> mounted = new ArrayList<>();
		JobCycle cycle = world.cycle(spec -> {
			world.ran.add(spec);
			try (var paths = Files.walk(spec.input())) {
				paths.filter(Files::isRegularFile)
						.forEach(path -> mounted.add(spec.input().relativize(path).toString().replace('\\', '/')));
			} catch (java.io.IOException e) {
				throw new java.io.UncheckedIOException(e);
			}
			world.nanos += Duration.ofMillis(1234).toNanos();
			return exited();
		}, corridor(completed("bien")));
		Job job = job();

		assertThat(run(cycle, job)).isEqualTo(End.DONE);

		assertThat(world.ran).singleElement().satisfies(spec -> {
			assertThat(spec.image()).isEqualTo(Configs.IMAGE);
			assertThat(spec.limits()).isEqualTo(job.limits());
			assertThat(spec.command()).containsExactly("corredor");
			assertThat(spec.jobId()).isEqualTo(job.jobId());
		});
		// Solo el proyecto: los tar bajados quedan fuera de lo que ve el contenedor.
		assertThat(mounted).containsExactlyInAnyOrder("src/Main.java", "MainTest.java");
		assertThat(world.submitted).containsExactly(new Result(Result.Outcome.COMPLETED, null, List.of(), "bien", "",
				1234));
		assertThat(world.log()).contains(job.jobId() + " mandado: COMPLETED");
	}

	// ---- Criterio 29

	@Test
	void sobre_el_techo_se_devuelve_rejected_sin_bajar_ni_crear_contenedor() {
		assertThat(run(world.cycle(), job(new Job.Limits(1, 32, 60, 4096), "{}"))).isEqualTo(End.DONE);

		assertThat(world.submitted).containsExactly(Result.rejected("MEMORY_OUT_OF_RANGE"));
		assertThat(world.downloads).isEmpty();
		assertThat(world.ran).isEmpty();
	}

	@Test
	void un_plan_que_no_se_entiende_se_devuelve_rejected_sin_correr() {
		for (String plan : List.of("{\"stripComponents\":2}", "{\"stripComponents\":\"1\"}")) {
			run(world.cycle(), job(new Job.Limits(1, 32, 60, 256), plan));
		}
		run(world.cycle(spec -> {
			throw new AssertionError("no se corre");
		}, new Corridor() {
			@Override
			public List<String> command(Job job) throws PlanRejected {
				throw new PlanRejected("PLAN_SUITES");
			}

			@Override
			public Result result(Job job, ContainerRun run) {
				throw new AssertionError();
			}
		}), job());

		assertThat(world.submitted).extracting(Result::reason)
				.containsExactly("PLAN_STRIP_COMPONENTS", "PLAN_STRIP_COMPONENTS", "PLAN_SUITES");
		assertThat(world.downloads).isEmpty();
		assertThat(world.ran).isEmpty();
	}

	// ---- Criterio 27

	@Test
	void un_archivo_hostil_se_devuelve_rejected_sin_crear_contenedor() {
		world.source = Tars.withSymlink();

		assertThat(run(world.cycle(), job())).isEqualTo(End.DONE);

		assertThat(world.submitted).containsExactly(Result.rejected("SOURCE_ENTRY_TYPE"));
		assertThat(world.ran).isEmpty();
	}

	// ---- Fallas de la máquina: no se informa nada

	@Test
	void si_falla_docker_no_manda_nada() {
		End end = run(world.cycle(spec -> {
			throw new ContainerException("Falló el pedido a Docker: create.");
		}, corridor(completed(""))), job());

		assertThat(end).isEqualTo(End.FAILED);
		assertThat(world.submitted).isEmpty();
		assertThat(world.log()).contains("sin resultado", "create");
	}

	@Test
	void si_falla_el_disco_no_manda_nada() throws Exception {
		Path root = dir.resolve("aulaquest-grader-" + world.config.workerId() + "-jobs");
		world.folders.close();
		Files.delete(root.resolve("lock"));
		Files.delete(root);
		Files.createFile(root);

		assertThat(run(world.cycle(), job())).isEqualTo(End.FAILED);

		assertThat(world.submitted).isEmpty();
		assertThat(world.log()).contains("falló el disco");
		Files.delete(root);
		Files.createDirectory(root);
	}

	@Test
	void una_falla_inesperada_no_manda_nada_ni_escribe_su_mensaje() {
		End end = run(world.cycle(spec -> {
			throw new IllegalStateException("class CodigoDelAlumno");
		}, corridor(completed(""))), job());

		assertThat(end).isEqualTo(End.FAILED);
		assertThat(world.submitted).isEmpty();
		assertThat(world.log()).contains("IllegalStateException");
	}

	@ParameterizedTest
	@CsvSource({ "NOT_FOUND, DISCARDED", "CLOSED, DISCARDED", "UNAVAILABLE, FAILED", "UNAUTHORIZED, FAILED", "REFUSED, FAILED",
			"TOO_LARGE, FAILED" })
	void si_no_puede_bajar_no_corre_ni_manda(Kind kind, End expected) {
		world.downloadFails = kind;

		assertThat(run(world.cycle(), job())).isEqualTo(expected);

		assertThat(world.ran).isEmpty();
		assertThat(world.submitted).isEmpty();
	}

	// ---- Mandar el resultado

	@Test
	void con_el_monolito_caido_insiste_con_el_mismo_resultado_sin_volver_a_correr() {
		world.submissions.addAll(List.of(Kind.UNAVAILABLE, Kind.UNAVAILABLE));

		assertThat(run(world.cycle(), job())).isEqualTo(End.DONE);

		assertThat(world.ran).hasSize(1);
		assertThat(world.submitted).hasSize(3).allMatch(result -> result == world.submitted.getFirst());
		assertThat(waits).containsExactly(Duration.ofSeconds(1), Duration.ofSeconds(2));
	}

	@Test
	void deja_de_insistir_cuando_el_lease_ya_no_puede_estar_vivo() {
		for (int i = 0; i < 100; i++) {
			world.submissions.add(Kind.UNAVAILABLE);
		}

		assertThat(run(world.cycle(), job())).isEqualTo(End.FAILED);

		// 60 s del trabajo y 150 de margen; cada espera el doble, hasta 60 s.
		assertThat(waits).extracting(Duration::toSeconds).containsExactly(1L, 2L, 4L, 8L, 16L, 32L, 60L, 60L, 60L);
		assertThat(world.submitted).hasSize(10);
	}

	@Test
	void apagandose_no_insiste() {
		world.submissions.add(Kind.UNAVAILABLE);

		assertThat(world.cycle().run(job(), world.nanos, time -> false)).isEqualTo(End.FAILED);

		assertThat(world.submitted).hasSize(1);
	}

	@ParameterizedTest
	@CsvSource({ "NOT_FOUND, DISCARDED", "CLOSED, DISCARDED", "UNAUTHORIZED, FAILED", "REFUSED, FAILED", "PROTOCOL, FAILED" })
	void si_el_monolito_no_lo_acepta_no_manda_otro(Kind kind, End expected) {
		world.submissions.add(kind);

		assertThat(run(world.cycle(), job())).isEqualTo(expected);

		assertThat(world.submitted).hasSize(1);
		assertThat(waits).isEmpty();
		assertThat(world.log()).contains("sin resultado").doesNotContain(" mandado: ");
	}

	// ---- Salidas a 64 KiB

	@Test
	void las_salidas_van_recortadas_a_64_kib_de_utf8() {
		// Lo que sale de leer 64 KiB que no son UTF-8: cada byte es un carácter de 3.
		Result huge = completed("�".repeat(65_536));

		run(world.cycle(spec -> exited(), corridor(huge)), job());

		assertThat(world.submitted.getFirst().stdout()).hasSize(21_845);
	}

	@Test
	void recorta_por_bytes_y_se_queda_con_el_final() {
		assertThat(JobCycle.fit("x" + "a".repeat(65_535))).hasSize(65_536).startsWith("x");
		assertThat(JobCycle.fit("x" + "a".repeat(65_536))).hasSize(65_536).startsWith("a");
		for (String unit : List.of("ñ", "한", "😀", "\ud800")) {
			String fitted = JobCycle.fit(unit.repeat(70_000) + "fin");
			assertThat(fitted).endsWith("fin");
			assertThat(fitted.getBytes(StandardCharsets.UTF_8).length).isBetween(21_000, 65_536);
			assertThat(fitted.chars().noneMatch(c -> Character.isSurrogate((char) c))).isEqualTo(!unit.equals("😀"));
		}
		assertThat(JobCycle.fit(null)).isNull();
	}
}
