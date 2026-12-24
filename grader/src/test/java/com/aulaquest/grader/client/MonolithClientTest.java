package com.aulaquest.grader.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.grader.client.MonolithClient.FileKind;
import com.aulaquest.grader.client.MonolithClient.Policy;
import com.aulaquest.grader.client.MonolithClient.Receipt;
import com.aulaquest.grader.client.MonolithException.Kind;
import com.aulaquest.grader.config.Configs;
import com.aulaquest.grader.job.Ceiling;
import com.aulaquest.grader.job.Job;
import com.aulaquest.grader.job.Lease;
import com.aulaquest.grader.job.Result;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.json.JsonMapper;

@Timeout(60)
class MonolithClientTest {

	private static final String ID = "0f8fad5b-d9cb-469f-a165-70867728950e";
	private static final String LEASE = "l".repeat(43);
	private static final String CLAIM = """
			{"jobId":"%s","lease":"%s","leaseExpiresAt":"2026-01-01T00:00:00Z","profile":"java21-junit",
			 "limits":{"cpus":2.0,"pids":512,"timeoutSeconds":120,"memoryMb":1024},"runPlan":{"suites":[]}}
			""".formatted(ID, LEASE);
	private static final Policy FAST = new Policy(Duration.ofSeconds(5), Duration.ofSeconds(10),
			Duration.ofSeconds(10), 3, Duration.ofMillis(1));

	@TempDir
	Path dir;

	private FakeMonolith monolith;
	private MonolithClient client;

	@BeforeEach
	void setUp() throws Exception {
		monolith = new FakeMonolith();
		client = client(FAST);
	}

	@AfterEach
	void tearDown() {
		client.close();
		monolith.close();
	}

	private MonolithClient client(Policy policy) throws Exception {
		return new MonolithClient(Configs.against(dir, monolith.url()), policy);
	}

	private Job job() {
		return new Job(UUID.fromString(ID), new Lease(LEASE), Instant.EPOCH, "java21-junit",
				new Job.Limits(2, 512, 120, 1024), new JsonMapper().createObjectNode());
	}

	private static void fails(ThrowingCallable call, Kind kind) {
		assertThatThrownBy(call).isInstanceOfSatisfying(MonolithException.class, e -> {
			assertThat(e.kind()).isEqualTo(kind);
			assertThat(e).hasNoCause();
			assertThat(e.getMessage()).doesNotContain(Configs.TOKEN, LEASE);
		});
	}

	@Test
	void pide_trabajo_de_sus_perfiles_con_la_credencial() throws Exception {
		monolith.reply(200, CLAIM);

		Job claimed = client.claim().orElseThrow();

		assertThat(claimed.jobId()).hasToString(ID);
		assertThat(claimed.lease().value()).isEqualTo(LEASE);
		assertThat(claimed.limits()).isEqualTo(new Job.Limits(2, 512, 120, 1024));
		assertThat(claimed.runPlan().has("suites")).isTrue();
		assertThat(claimed.toString()).doesNotContain(LEASE);
		FakeMonolith.Received request = monolith.received.getFirst();
		assertThat(request.method()).isEqualTo("POST");
		assertThat(request.path()).isEqualTo("/api/v1/grading/worker/claims");
		assertThat(request.headers().getFirst("Authorization")).isEqualTo("Bearer " + Configs.TOKEN);
		assertThat(new JsonMapper().readTree(request.body())).isEqualTo(new JsonMapper()
				.readTree("{\"workerId\":\"grader-1\",\"profiles\":[\"java21-junit\"],\"contract\":2}"));
	}

	@Test
	void sin_trabajo_es_vacio() throws Exception {
		monolith.reply(204, "");

		assertThat(client.claim()).isEmpty();
	}

	@Test
	void pedir_trabajo_no_se_repite() {
		monolith.reply(503, "");
		monolith.reply(200, CLAIM);

		fails(client::claim, Kind.UNAVAILABLE);
		assertThat(monolith.received).hasSize(1);
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = { "\"jobId\":\" | \"jobId\":\"x", "\"lease\":\"l | \"lease\":\"l l",
			"\"pids\":512, | ", "\"memoryMb\":1024 | \"memoryMb\":10.5", "\"memoryMb\":1024 | \"memoryMb\":4294967297",
			"{\"suites\":[]} | []", "\"cpus\":2.0 | \"cpus\":\"2\"", "\"profile\" | \"lease\":\"a\",\"profile\"" })
	void una_respuesta_fuera_del_contrato_no_es_un_trabajo(String from, String to) {
		String changed = CLAIM.replace(from, to == null ? "" : to);
		assertThat(changed).isNotEqualTo(CLAIM);
		monolith.reply(200, changed);

		fails(client::claim, Kind.PROTOCOL);
	}

	@Test
	void un_limite_que_no_conoce_se_rechaza_y_un_campo_nuevo_del_trabajo_se_ignora() throws Exception {
		monolith.reply(200, CLAIM.replace("\"pids\":512", "\"pids\":512,\"gpus\":8"));
		monolith.reply(200, CLAIM.replace("\"runPlan\"", "\"priority\":{\"gpus\":8},\"runPlan\""));
		var config = Configs.against(dir, monolith.url());

		assertThat(Ceiling.rejection(client.claim().orElseThrow(), config)).contains("LIMIT_NOT_SUPPORTED");
		assertThat(Ceiling.rejection(client.claim().orElseThrow(), config)).isEmpty();
	}

	@Test
	void lee_un_plan_con_toda_la_profundidad_que_el_monolito_acepta() throws Exception {
		// 500 niveles contando el objeto del plan.
		String deepest = "{\"a\":" + "[".repeat(499) + "]".repeat(499) + "}";
		monolith.reply(200, CLAIM.replace("{\"suites\":[]}", deepest));
		monolith.reply(200, CLAIM.replace("{\"suites\":[]}", "{\"a\":[" + deepest + "]}"));

		assertThat(client.claim().orElseThrow().toString()).contains("runPlan={\"a\":[[[");
		fails(client::claim, Kind.PROTOCOL);
	}

	@Test
	void una_respuesta_con_algo_despues_del_objeto_no_es_un_trabajo() {
		monolith.reply(200, CLAIM + "{}");

		fails(client::claim, Kind.PROTOCOL);
	}

	@Test
	void no_baja_sobre_un_archivo_que_ya_esta() throws Exception {
		Path target = Files.writeString(dir.resolve("source.tar"), "ajeno");

		assertThatThrownBy(() -> client.download(job(), FileKind.SOURCE, target))
				.isInstanceOf(IllegalArgumentException.class);
		assertThat(target).hasContent("ajeno");
		assertThat(monolith.received).isEmpty();
	}

	@Test
	void una_respuesta_de_trabajo_enorme_se_corta() {
		monolith.reply(200, " ".repeat((int) MonolithClient.MAX_CLAIM_BYTES) + CLAIM);

		fails(client::claim, Kind.TOO_LARGE);
	}

	@Test
	void no_sigue_redirecciones_con_la_credencial() {
		monolith.redirect(monolith.url() + "/otro");
		monolith.reply(200, CLAIM);

		fails(client::claim, Kind.REFUSED);
		assertThat(monolith.received).hasSize(1);
	}

	@Test
	void baja_un_archivo_de_10_mib_justos_con_el_lease() throws Exception {
		byte[] content = new byte[(int) MonolithClient.MAX_FILE_BYTES];
		content[content.length - 1] = 7;
		monolith.reply(200, content);
		Path target = dir.resolve("source.tar");

		client.download(job(), FileKind.SOURCE, target);

		assertThat(Files.readAllBytes(target)).isEqualTo(content);
		FakeMonolith.Received request = monolith.received.getFirst();
		assertThat(request.path()).isEqualTo("/api/v1/grading/worker/jobs/" + ID + "/source");
		assertThat(request.headers().getFirst("X-Grading-Lease")).isEqualTo(LEASE);
		assertThat(request.headers().getFirst("Authorization")).isEqualTo("Bearer " + Configs.TOKEN);
	}

	@Test
	void un_byte_mas_de_10_mib_se_corta_sin_reintentar_y_no_queda_nada() {
		monolith.reply(200, new byte[(int) MonolithClient.MAX_FILE_BYTES + 1]);
		Path target = dir.resolve("tests.tar");

		fails(() -> client.download(job(), FileKind.TESTS, target), Kind.TOO_LARGE);
		assertThat(target).doesNotExist();
		assertThat(monolith.received).hasSize(1);
	}

	@Test
	void una_bajada_cortada_se_repite_y_queda_entera() throws Exception {
		monolith.truncated(new byte[] { 1, 2 });
		monolith.reply(502, "");
		monolith.reply(200, new byte[] { 1, 2, 3 });
		Path target = dir.resolve("source.tar");

		client.download(job(), FileKind.SOURCE, target);

		assertThat(Files.readAllBytes(target)).containsExactly(1, 2, 3);
	}

	@Test
	void los_reintentos_tienen_tope_y_no_queda_una_bajada_a_medias() {
		for (int i = 0; i < 4; i++) {
			monolith.truncated(new byte[] { 1 });
		}
		Path target = dir.resolve("source.tar");

		fails(() -> client.download(job(), FileKind.SOURCE, target), Kind.UNAVAILABLE);
		assertThat(monolith.received).hasSize(3);
		assertThat(target).doesNotExist();
	}

	@Test
	void el_plazo_incluye_el_cuerpo() throws Exception {
		monolith.stalled();
		try (MonolithClient impatient = client(new Policy(Duration.ofSeconds(5), Duration.ofMillis(500),
				Duration.ofMillis(500), 1, Duration.ZERO))) {
			fails(impatient::claim, Kind.UNAVAILABLE);
		}
	}

	@Test
	void manda_el_resultado_con_los_campos_del_contrato() throws Exception {
		monolith.reply(200, "{\"jobId\":\"" + ID + "\",\"repeated\":false}");
		Result result = new Result(Result.Outcome.COMPLETED, null,
				List.of(new Result.Suite("base", new BigDecimal("1.50"), new BigDecimal("2"), 1, 2)), "salida", "", 12);

		assertThat(client.submit(job(), result)).isEqualTo(Receipt.SAVED);

		FakeMonolith.Received request = monolith.received.getFirst();
		assertThat(request.path()).isEqualTo("/api/v1/grading/worker/jobs/" + ID + "/result");
		assertThat(request.headers().getFirst("X-Grading-Lease")).isEqualTo(LEASE);
		assertThat(new JsonMapper().readTree(request.body())).isEqualTo(new JsonMapper().readTree("""
				{"outcome":"COMPLETED","reason":null,"stdout":"salida","stderr":"","durationMs":12,
				 "suites":[{"suiteId":"base","earned":1.50,"max":2,"passedTests":1,"totalTests":2}]}
				"""));
	}

	@Test
	void el_resultado_se_repite_hasta_que_el_monolito_contesta() throws Exception {
		monolith.reply(500, "");
		monolith.reply(429, "");
		monolith.reply(200, "{\"repeated\":true}");

		assertThat(client.submit(job(), Result.rejected("MEMORY_OUT_OF_RANGE"))).isEqualTo(Receipt.REPEATED);
		assertThat(monolith.received).hasSize(3).extracting(FakeMonolith.Received::body).containsOnly(
				monolith.received.getFirst().body());
	}

	@ParameterizedTest
	@CsvSource({ "400, REFUSED", "401, UNAUTHORIZED", "404, NOT_FOUND", "409, CLOSED", "413, REFUSED" })
	void un_no_del_monolito_no_se_repite(int status, Kind kind) {
		monolith.reply(status, "{\"detail\":\"" + LEASE + "\"}");

		fails(() -> client.submit(job(), Result.rejected("X")), kind);
		assertThat(monolith.received).hasSize(1);
	}
}
