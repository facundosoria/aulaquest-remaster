package com.aulaquest.grader.worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;

import com.aulaquest.grader.container.ContainerRun;
import com.aulaquest.grader.container.ContainerRun.Ending;
import com.aulaquest.grader.job.Job;
import com.aulaquest.grader.job.Result;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Criterios 4 y 41 de {@code grading-confianza}: qué le llega a cada monolito de la misma corrida. */
class ContratoCicloTest {

	private static final String IMAGE = "sha256:" + "c".repeat(64);
	private static final String PLAN = "{\"schema\":1,\"stripComponents\":1,\"suites\":[{\"id\":\"uno\","
			+ "\"selectors\":[\"T\"],\"timeoutSeconds\":30,\"points\":10}]}";

	@TempDir
	Path dir;

	private static Job job(int contract) {
		Job job = World.job(new Job.Limits(1, 32, 60, 256), PLAN);
		return new Job(job.jobId(), job.lease(), job.leaseExpiresAt(), job.profile(), job.limits(), job.runPlan(),
				contract);
	}

	private static ContainerRun run(int exit, String stdout) {
		return new ContainerRun(Ending.EXITED, exit, stdout, "", false, 0, IMAGE);
	}

	@Test
	void a_un_monolito_anterior_no_se_le_manda_nada_nuevo() throws Exception {
		World world = new World(dir);
		try {
			ContainerRun failed = run(0, "\ngrader1 failed COMPILE\n\ngrader1 end 0\n");
			ContainerRun killed = run(137, "\ngrader1 compiled\n");
			for (int contract : new int[] { 1, 2 }) {
				world.cycle(spec -> failed, new JavaCorridor()).run(job(contract), 0, time -> false);
				world.cycle(spec -> killed, new JavaCorridor()).run(job(contract), 0, time -> false);
			}

			// Del primero, la muerte no deja resultado: tres envíos y no cuatro.
			assertThat(world.submitted).extracting(Result::reason).containsExactly(null, null, "KILLED_AFTER_START");
			assertThat(world.submitted).extracting(Result::image).containsExactly(null, IMAGE, IMAGE);
			assertThat(world.submitted.get(0).suites()).extracting(Result.Suite::reason).containsOnlyNulls();
			assertThat(world.submitted.get(1).suites()).extracting(Result.Suite::reason).containsExactly("COMPILE");
		} finally {
			world.folders.close();
		}
	}
}
