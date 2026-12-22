package com.aulaquest.grader.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.grader.config.Configs;
import com.aulaquest.grader.config.GraderConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.json.JsonMapper;

class CeilingTest {

	@TempDir
	Path dir;

	private Job job(String profile, double cpus, int pids, int timeout, int memory) {
		return new Job(UUID.randomUUID(), new Lease("l".repeat(43)), Instant.EPOCH, profile,
				new Job.Limits(cpus, pids, timeout, memory), new JsonMapper().createObjectNode());
	}

	private GraderConfig config() throws Exception {
		return Configs.against(dir, "http://localhost");
	}

	@Test
	void justo_en_el_techo_se_corre() throws Exception {
		assertThat(Ceiling.rejection(job("java21-junit", 2, 512, 120, 1024), config())).isEmpty();
	}

	@ParameterizedTest
	@CsvSource({ "java21-junit, 2, 512, 120, 1025, MEMORY_OUT_OF_RANGE",
			"java21-junit, 2, 512, 121, 1024, TIMEOUT_OUT_OF_RANGE",
			"java21-junit, 2.01, 512, 120, 1024, CPU_OUT_OF_RANGE",
			"java21-junit, 2, 513, 120, 1024, PIDS_OUT_OF_RANGE",
			"java21-junit, 2, 512, 120, 0, MEMORY_OUT_OF_RANGE",
			"java21-junit, 2, 0, 120, 1024, PIDS_OUT_OF_RANGE",
			"java21-junit, 0, 512, 120, 1024, CPU_OUT_OF_RANGE",
			"java21-junit, 2, 512, 0, 1024, TIMEOUT_OUT_OF_RANGE",
			"node22-vitest, 1, 1, 1, 1, PROFILE_NOT_CONFIGURED",
			"otro, 1, 1, 1, 1, PROFILE_NOT_CONFIGURED" })
	void fuera_del_techo_o_sin_limite_se_rechaza(String profile, double cpus, int pids, int timeout, int memory,
			String reason) throws Exception {
		assertThat(Ceiling.rejection(job(profile, cpus, pids, timeout, memory), config())).contains(reason);
	}
}
