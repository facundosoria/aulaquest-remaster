package com.aulaquest.grader.worker;

import com.aulaquest.grader.archive.ProjectAssembler;
import static com.aulaquest.grader.worker.World.completed;
import static com.aulaquest.grader.worker.World.exited;
import static com.aulaquest.grader.worker.World.job;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.aulaquest.grader.archive.TarFiles;
import com.aulaquest.grader.container.ContainerRun;
import com.aulaquest.grader.container.ContainerSpec;
import com.aulaquest.grader.job.Job;
import com.aulaquest.grader.job.Result;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JavaCorridorTest {

	private static final String SUITE =
			"{\"id\":\"basicos\",\"selectors\":[\"ej.MainTest\",\"OtraTest\"],\"timeoutSeconds\":30,\"points\":10}";
	private static final String PLAN = plan(SUITE);

	private final JavaCorridor corridor = new JavaCorridor() {
		@Override
		public Result result(Job job, ContainerRun run) {
			return completed("leido");
		}
	};

	@TempDir
	Path dir;

	private World world;

	@BeforeEach
	void open() {
		world = new World(dir);
	}

	@AfterEach
	void close() throws Exception {
		world.folders.close();
	}

	private static String plan(String... suites) {
		return "{\"schema\":1,\"stripComponents\":1,\"suites\":[" + String.join(",", suites) + "]}";
	}

	private String reason(String plan) {
		try {
			corridor.command(job(new Job.Limits(1, 32, 60, 256), plan));
			return "aceptado";
		} catch (Corridor.PlanRejected e) {
			return e.getMessage();
		}
	}

	@Test
	void el_plan_de_practical_se_acepta() throws Exception {
		assertThat(corridor.command(job(new Job.Limits(1, 32, 60, 256), PLAN))).containsExactly("/input/grader.plan");
	}

	@Test
	void lo_que_no_se_entiende_se_rechaza_con_motivo() {
		assertThat(reason("{\"suites\":[" + SUITE + "]}")).isEqualTo("PLAN_SCHEMA");
		assertThat(reason(PLAN.replace("\"schema\":1", "\"schema\":2"))).isEqualTo("PLAN_SCHEMA");
		assertThat(reason(PLAN.replace("\"schema\":1", "\"schema\":1,\"extra\":0"))).isEqualTo("PLAN_UNKNOWN_KEY");
		assertThat(reason(PLAN.replace("\"points\":10", "\"points\":10,\"args\":[]"))).isEqualTo("PLAN_UNKNOWN_KEY");
		assertThat(reason(plan("7"))).isEqualTo("PLAN_UNKNOWN_KEY");
		assertThat(reason(plan())).isEqualTo("PLAN_SUITES");
		assertThat(reason(plan(numbered(51)))).isEqualTo("PLAN_SUITES");
		assertThat(reason(plan(numbered(50)))).isEqualTo("aceptado");
		assertThat(reason(plan(SUITE, SUITE))).isEqualTo("PLAN_SUITE_ID");
		for (String id : List.of("\"\"", "\"a b\"", "\"a\\nb\"", "\"../x\"", "\"a.\"", "7", "\"" + "a".repeat(65) + "\"")) {
			assertThat(reason(plan(SUITE.replace("\"basicos\"", id)))).as(id).isEqualTo("PLAN_SUITE_ID");
		}
		for (String selector : List.of("\"\"", "\"A B\"", "\"A#metodo\"", "\"A\\ntest x\"", "\"a..B\"", "\"--help\"",
				"7", "\"" + "a".repeat(301) + "\"")) {
			assertThat(reason(plan(SUITE.replace("\"OtraTest\"", selector)))).as(selector).isEqualTo("PLAN_SELECTOR");
		}
		assertThat(reason(plan(SUITE.replace("[\"ej.MainTest\",\"OtraTest\"]", "[]")))).isEqualTo("PLAN_SELECTOR");
		for (String time : List.of("0", "3601", "1.5", "\"30\"")) {
			assertThat(reason(plan(SUITE.replace(":30,", ":" + time + ",")))).as(time).isEqualTo("PLAN_TIMEOUT");
		}
		assertThat(reason(plan(SUITE.replace("\"points\":10", "\"points\":0")))).isEqualTo("PLAN_POINTS");
	}

	private static String[] numbered(int count) {
		List<String> suites = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			suites.add(SUITE.replace("basicos", "s" + i));
		}
		return suites.toArray(String[]::new);
	}

	@Test
	void el_proyecto_llega_al_contenedor_solo_con_java_y_el_plan_del_corredor() {
		world.source = TarFiles.of("src/Main.java", "class Main {}", "junit-platform.properties", "x=y",
				"META-INF/services/org.junit.jupiter.api.extension.Extension", "Main", "datos/casos.txt", "1",
				"src/application.properties", "a=b", "grader.plan/Falso.java", "class Falso {}");
		List<ContainerSpec> specs = new ArrayList<>();
		List<String> mounted = new ArrayList<>();
		List<String> plan = new ArrayList<>();
		world.claims.add(job(new Job.Limits(1, 32, 60, 256), PLAN));

		world.cycle(spec -> {
			specs.add(spec);
			try (var walk = Files.walk(spec.input())) {
				walk.filter(Files::isRegularFile)
						.forEach(file -> mounted.add(spec.input().relativize(file).toString().replace('\\', '/')));
				plan.addAll(Files.readAllLines(spec.input().resolve("grader.plan")));
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
			return exited();
		}, corridor).run(job(new Job.Limits(1, 32, 60, 256), PLAN), 0, time -> false);

		assertThat(mounted).containsExactlyInAnyOrder("src/Main.java", "MainTest.java", "grader.plan");
		assertThat(plan).containsExactly("suite basicos 30 ej.MainTest OtraTest", "test MainTest.java");
		ContainerSpec spec = specs.getFirst();
		assertThat(spec.hidden()).containsExactly(spec.input().resolve("MainTest.java"),
				spec.input().resolve("grader.plan"));
		assertThat(spec.stdoutBytes()).isEqualTo(5 * 1024 * 1024);
		assertThat(world.submitted).singleElement().extracting(Result::stdout).isEqualTo("leido");
	}

	@Test
	void un_plan_rechazado_no_baja_ni_corre_nada() {
		world.cycle(spec -> exited(), corridor).run(job(), 0, time -> false);

		assertThat(world.downloads).isEmpty();
		assertThat(world.submitted).singleElement().extracting(Result::reason).isEqualTo("PLAN_SCHEMA");
	}

	// ---- La prueba de la solución (grading-confianza/T4)

	/** Byte por byte lo que arma {@code practical} ({@code RunPlan.referenceJson}). */
	private static final String REFERENCE_PLAN = "{\"schema\":2,\"stripComponents\":1,\"solution\":\"REFERENCE\",\"suites\":["
			+ SUITE + "]}";

	@Test
	void el_plan_de_la_solucion_pide_la_solucion_y_el_de_una_entrega_no() throws Exception {
		assertThat(reason(REFERENCE_PLAN)).isEqualTo("aceptado");
		assertThat(corridor.code(job(new Job.Limits(1, 32, 60, 256), REFERENCE_PLAN)))
				.isEqualTo(ProjectAssembler.Code.REFERENCE);
		assertThat(corridor.code(job(new Job.Limits(1, 32, 60, 256), PLAN))).isEqualTo(ProjectAssembler.Code.STUDENT);
	}

	@Test
	void ningun_schema_vale_sin_lo_suyo_ni_con_lo_del_otro() {
		assertThat(reason(PLAN.replace("\"schema\":1", "\"schema\":1,\"solution\":\"REFERENCE\"")))
				.isEqualTo("PLAN_UNKNOWN_KEY");
		assertThat(reason(REFERENCE_PLAN.replace("\"REFERENCE\"", "\"MAIN\""))).isEqualTo("PLAN_SCHEMA");
		assertThat(reason(REFERENCE_PLAN.replace("\"REFERENCE\"", "null"))).isEqualTo("PLAN_SCHEMA");
		assertThat(reason(REFERENCE_PLAN.replace("\"schema\":2", "\"schema\":3"))).isEqualTo("PLAN_UNKNOWN_KEY");
		assertThat(reason(REFERENCE_PLAN.replace("\"schema\":2", "\"schema\":\"2\""))).isEqualTo("PLAN_UNKNOWN_KEY");
	}

	@Test
	void el_ciclo_le_pide_la_solucion_al_armador_y_sin_ella_rechaza_el_trabajo() {
		Job job = job(new Job.Limits(1, 32, 60, 256), REFERENCE_PLAN);

		world.cycle(spec -> exited(), corridor).run(job, 0, time -> false);

		assertThat(world.submitted).singleElement().extracting(Result::reason).isEqualTo("REFERENCE_EMPTY");
	}
}
