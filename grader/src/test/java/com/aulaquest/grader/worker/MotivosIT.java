package com.aulaquest.grader.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.aulaquest.grader.archive.TarFiles;
import com.aulaquest.grader.client.Monolith;
import com.aulaquest.grader.client.MonolithClient.FileKind;
import com.aulaquest.grader.client.MonolithClient.Receipt;
import com.aulaquest.grader.config.Configs;
import com.aulaquest.grader.config.GraderConfig;
import com.aulaquest.grader.container.ContainerRunner;
import com.aulaquest.grader.container.DockerApi;
import com.aulaquest.grader.job.Job;
import com.aulaquest.grader.job.Result;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/**
 * Los motivos y la imagen con el corredor de verdad (criterios 7 y 15 de {@code grading-confianza}), en dos
 * contenedores: uno corre tres suites que no se cuentan y una que sí; en el otro la solución no compila.
 */
@Timeout(180)
class MotivosIT {

	private static DockerApi docker;
	private static String image;

	@TempDir
	Path dir;

	@BeforeAll
	@Timeout(900)
	static void build() throws Exception {
		docker = DockerApi.connect(System::getenv);
		image = JavaImage.build();
		docker.verify(List.of(image));
	}

	private static String suite(String id, int seconds, String testClass) {
		return "{\"id\":\"" + id + "\",\"selectors\":[\"" + testClass + "\"],\"timeoutSeconds\":" + seconds
				+ ",\"points\":10}";
	}

	private static String plan(String... suites) {
		return "{\"schema\":2,\"stripComponents\":1,\"solution\":\"REFERENCE\",\"suites\":["
				+ String.join(",", suites) + "]}";
	}

	private static String test(String name, String annotations, String body) {
		return "import static org.junit.jupiter.api.Assertions.*;\nimport org.junit.jupiter.api.*;\n" + annotations
				+ " class " + name + " { @Test void una() throws Exception { " + body + " } }";
	}

	@Test
	void cada_suite_que_no_se_cuenta_dice_por_que_y_va_la_imagen() throws Exception {
		byte[] main = TarFiles.of("src/Uno.java", "public class Uno {}");
		byte[] tests = TarFiles.of("tests/BienTest.java", test("BienTest", "", "new Uno();"),
				"tests/ApagadaTest.java", test("ApagadaTest", "@Disabled", ""),
				"tests/LentaTest.java", test("LentaTest", "", "Thread.sleep(60_000);"),
				"tests/GrandeTest.java", test("GrandeTest", "", "fail(\"x\".repeat(4_000_000));"),
				"tests/reference/src/Uno.java", "public class Uno {}");

		Result result = grade(plan(suite("bien", 30, "BienTest"), suite("apagada", 30, "ApagadaTest"),
				suite("lenta", 5, "LentaTest"), suite("grande", 30, "GrandeTest")), main, tests);

		assertThat(result.suites()).extracting(Result.Suite::suiteId, Result.Suite::totalTests, Result.Suite::reason)
				.as(result.stderr()).containsExactly(tuple("bien", 1, null), tuple("apagada", 0, "NOT_WHOLE"),
						tuple("lenta", 0, "TIMEOUT"), tuple("grande", 0, "REPORT_TOO_LARGE"));
		// El mismo número que fija la imagen en la configuración del worker.
		assertThat(result.image()).isEqualTo(image.substring(image.indexOf('@') + 1));
	}

	@Test
	void si_a_la_imagen_le_falta_una_biblioteca_el_motivo_es_que_no_compila() throws Exception {
		byte[] main = TarFiles.of("src/Uno.java", "public class Uno {}");
		byte[] tests = TarFiles.of("tests/BienTest.java", test("BienTest", "", ""), "tests/reference/src/Uno.java",
				"public class Uno { org.mockito.Mock falta; }");

		Result result = grade(plan(suite("bien", 30, "BienTest")), main, tests);

		assertThat(result.suites()).extracting(Result.Suite::reason).as(result.stderr()).containsExactly("COMPILE");
		assertThat(result.stderr()).contains("org.mockito");
	}

	private Result grade(String plan, byte[] source, byte[] tests) throws Exception {
		List<Result> sent = new ArrayList<>();
		Monolith monolith = new Monolith() {
			@Override
			public Optional<Job> claim() {
				return Optional.empty();
			}

			@Override
			public void download(Job job, FileKind kind, Path target) {
				try {
					Files.write(target, kind == FileKind.SOURCE ? source : tests);
				} catch (IOException e) {
					throw new UncheckedIOException(e);
				}
			}

			@Override
			public Receipt submit(Job job, Result result) {
				sent.add(result);
				return Receipt.SAVED;
			}
		};
		var values = Configs.valid();
		values.put("profile.java21-junit.image", image);
		GraderConfig config = GraderConfig.load(Configs.write(dir, values), name -> Configs.TOKEN);
		World world = new World(Files.createTempDirectory(dir, "trabajo"));
		Job job = World.job(new Job.Limits(2, 256, 90, 1024), plan);
		job = new Job(job.jobId(), job.lease(), job.leaseExpiresAt(), job.profile(), job.limits(), job.runPlan(), 2);

		try (WorkFolders folders = world.folders) {
			new JobCycle(config, monolith, new ContainerRunner(docker, System.err)::run, new JavaCorridor(), folders,
					System::nanoTime, world.log).run(job, System.nanoTime(), time -> false);
		}

		assertThat(sent).as(world.log()).hasSize(1);
		return sent.getFirst();
	}
}
