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
 * La prueba de la solución de punta a punta (criterio 5 de {@code grading-confianza}): con los mismos dos archivos, el
 * plan {@code schema} 2 corre {@code tests/reference/} y aprueba, y el de una entrega corre {@code main} sin tocar y no.
 */
@Timeout(180)
class SolucionDeReferenciaIT {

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

	@Test
	void la_solucion_aprueba_y_main_sin_tocar_no() throws Exception {
		byte[] main = TarFiles.of("src/Suma.java",
				"public class Suma { public static int de(int a, int b) { return 0; } }");
		byte[] tests = TarFiles.of("tests/SumaTest.java", """
				import static org.junit.jupiter.api.Assertions.assertEquals;
				import org.junit.jupiter.api.Test;

				class SumaTest {
					@Test void suma() { assertEquals(5, Suma.de(2, 3)); }
				}
				""", "tests/reference/src/Suma.java",
				"public class Suma { public static int de(int a, int b) { return a + b; } }");
		String suites = "\"suites\":[{\"id\":\"s\",\"selectors\":[\"SumaTest\"],\"timeoutSeconds\":30,\"points\":10}]}";

		Result solution = grade("{\"schema\":2,\"stripComponents\":1,\"solution\":\"REFERENCE\"," + suites, main, tests);
		Result submission = grade("{\"schema\":1,\"stripComponents\":1," + suites, main, tests);

		assertThat(solution.outcome()).as(solution.stderr()).isEqualTo(Result.Outcome.COMPLETED);
		assertThat(solution.suites()).extracting(Result.Suite::passedTests, Result.Suite::totalTests)
				.as(solution.stderr()).containsExactly(tuple(1, 1));
		assertThat(submission.outcome()).as(submission.stderr()).isEqualTo(Result.Outcome.COMPLETED);
		assertThat(submission.suites()).extracting(Result.Suite::passedTests, Result.Suite::totalTests)
				.as(submission.stderr()).containsExactly(tuple(0, 1));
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
		Job job = World.job(new Job.Limits(2, 256, 60, 512), plan);

		try (WorkFolders folders = world.folders) {
			new JobCycle(config, monolith, new ContainerRunner(docker, System.err)::run, new JavaCorridor(), folders,
					System::nanoTime, world.log).run(job, System.nanoTime(), time -> false);
		}

		assertThat(sent).as(world.log()).hasSize(1);
		return sent.getFirst();
	}
}
