package com.aulaquest.grader.worker;

import static com.aulaquest.grader.worker.World.job;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import com.aulaquest.grader.config.Configs;
import com.aulaquest.grader.config.GraderConfig;
import com.aulaquest.grader.container.ContainerRun;
import com.aulaquest.grader.container.ContainerRunner;
import com.aulaquest.grader.container.ContainerSpec;
import com.aulaquest.grader.container.DockerApi;
import com.aulaquest.grader.container.ProbeImage;
import com.aulaquest.grader.job.Job;
import com.aulaquest.grader.job.Result;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;

/**
 * El ciclo entero con un contenedor de verdad y un monolito de mentira. El corredor de este test solo lista el
 * entorno y el proyecto; la imagen de la configuración se cambia por la de sondeo.
 */
@ResourceLock(ProbeImage.LOCK)
@Timeout(120)
@ExtendWith(ProbeImage.class)
class CicloIT {

	private static final String IMAGE =
			"alpine@sha256:69447917796609cfd4bc55d0e4989e311549510ca3c5ee4eb768e25dce5f78bc";

	@TempDir
	Path dir;

	@Test
	void el_proyecto_llega_al_contenedor_y_la_credencial_no() throws Exception {
		World world = new World(dir);
		assertThat(world.config.token().authorization()).endsWith(Configs.TOKEN);
		ContainerRunner runner = new ContainerRunner(DockerApi.connect(System::getenv), "it-" + UUID.randomUUID(),
				System.err);
		Corridor probe = new Corridor() {
			@Override
			public List<String> command(Job job) {
				return List.of("sh", "-c", "env; cat /proc/1/environ; cd /input; find . -type f | sort");
			}

			@Override
			public Result result(Job job, ContainerRun run) {
				return World.completed(run.stdout());
			}
		};
		Containers probed = spec -> runner.run(new ContainerSpec(spec.jobId(), IMAGE, spec.limits(), spec.command(),
				spec.input()));

		try {
			new JobCycle(world.config, world, probed, probe, world.folders, System::nanoTime, world.log).run(job(),
					System.nanoTime(), time -> false);
		} finally {
			world.folders.close();
		}

		assertThat(world.submitted).singleElement().satisfies(result -> assertThat(result.stdout())
				.contains("SUITE_HEAP_MB", "./src/Main.java", "./MainTest.java")
				.doesNotContain(Configs.TOKEN, World.LEASE, GraderConfig.TOKEN_VARIABLE));
		assertThat(world.folders()).isZero();
	}
}
