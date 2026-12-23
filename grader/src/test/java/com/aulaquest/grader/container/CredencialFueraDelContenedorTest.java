package com.aulaquest.grader.container;

import static com.aulaquest.grader.worker.World.completed;
import static com.aulaquest.grader.worker.World.corridor;
import static com.aulaquest.grader.worker.World.job;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;

import com.aulaquest.grader.config.Configs;
import com.aulaquest.grader.worker.JobCycle;
import com.aulaquest.grader.worker.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Criterio 28 del lado del worker: con la credencial cargada, nada de lo que se le pide a Docker la lleva. */
class CredencialFueraDelContenedorTest {

	@TempDir
	Path dir;

	@Test
	void ni_la_credencial_ni_el_lease_van_en_lo_que_se_le_pide_a_docker() throws Exception {
		World world = new World(dir);
		assertThat(world.config.token().authorization()).endsWith(Configs.TOKEN);
		FakeDocker docker = new FakeDocker();
		ContainerRunner runner = new ContainerRunner(new DockerApi(() -> docker), "uno", world.log);

		try {
			assertThat(world.cycle(runner::run, corridor(completed("")))
					.run(job(), world.nanos, time -> true)).isEqualTo(JobCycle.End.DONE);
		} finally {
			world.folders.close();
		}

		assertThat(docker.created).contains("SUITE_HEAP_MB").doesNotContain(Configs.TOKEN, World.LEASE);
		assertThat(docker.requests).noneMatch(line -> line.contains(Configs.TOKEN) || line.contains(World.LEASE));
	}
}
