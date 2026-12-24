package com.aulaquest.grader.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.grader.client.MonolithClient.Policy;
import com.aulaquest.grader.config.Configs;
import com.aulaquest.grader.job.Job;
import com.aulaquest.grader.job.Lease;
import com.aulaquest.grader.job.Result;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import tools.jackson.databind.json.JsonMapper;

/** Lo que el contrato 2 le suma al cliente del monolito. */
class ContratoClientTest {

	private static final String CLAIM = """
			{"jobId":"0f8fad5b-d9cb-469f-a165-70867728950e","lease":"%s","leaseExpiresAt":"2026-01-01T00:00:00Z",
			 "profile":"java21-junit","limits":{"cpus":2.0,"pids":512,"timeoutSeconds":120,"memoryMb":1024},
			 "runPlan":{"suites":[]}}
			""".formatted("l".repeat(43));

	@TempDir
	Path dir;

	private FakeMonolith monolith;
	private MonolithClient client;

	@BeforeEach
	void setUp() throws Exception {
		monolith = new FakeMonolith();
		client = new MonolithClient(Configs.against(dir, monolith.url()), new Policy(Duration.ofSeconds(5),
				Duration.ofSeconds(10), Duration.ofSeconds(10), 3, Duration.ofMillis(1)));
	}

	@AfterEach
	void tearDown() {
		client.close();
		monolith.close();
	}

	private static Job job() {
		return new Job(UUID.randomUUID(), new Lease("l".repeat(43)), Instant.EPOCH, "java21-junit",
				new Job.Limits(2, 512, 120, 1024), new JsonMapper().createObjectNode(), 2);
	}

	/** Criterio 4 de {@code grading-confianza}. */
	@Test
	void habla_el_contrato_2_solo_si_el_monolito_lo_dice() throws Exception {
		String two = CLAIM.replace("\"jobId\"", "\"contract\":2,\"jobId\"");
		for (String[] expected : new String[][] { { two, "2" }, { two.replace(":2,\"jobId", ":3,\"jobId"), "2" },
				{ CLAIM, "1" }, { two.replace(":2,\"jobId", ":1,\"jobId"), "1" },
				{ two.replace(":2,\"jobId", ":\"2\",\"jobId"), "1" } }) {
			monolith.reply(200, expected[0]);

			assertThat(client.claim().orElseThrow().contract()).isEqualTo(Integer.parseInt(expected[1]));
		}
	}

	@Test
	void la_imagen_y_los_motivos_van_con_sus_nombres() throws Exception {
		monolith.reply(200, "{\"repeated\":false}");
		Result result = new Result(Result.Outcome.COMPLETED, null, List.of(new Result.Suite("base",
				new BigDecimal("0"), new BigDecimal("2"), 0, 0, "COMPILE")), null, "", 1, "sha256:" + "a".repeat(64));

		client.submit(job(), result);

		assertThat(new JsonMapper().readTree(monolith.received.getFirst().body())).isEqualTo(new JsonMapper().readTree("""
				{"outcome":"COMPLETED","reason":null,"stdout":null,"stderr":"","durationMs":1,"image":"sha256:%s",
				 "suites":[{"suiteId":"base","earned":0,"max":2,"passedTests":0,"totalTests":0,"reason":"COMPILE"}]}
				""".formatted("a".repeat(64))));
	}
}
