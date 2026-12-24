package com.aulaquest.grader.job;

import java.math.BigDecimal;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * El cuerpo de {@code POST /jobs/{jobId}/result}: los nombres son los del monolito, que rechaza cualquier otro. Los que
 * agregó el contrato 2 ({@code image} y el motivo de una suite) no van si son nulos.
 *
 * @param image el identificador de la imagen que corrió, {@code sha256:} y 64 hexadecimales, sin nombre
 */
public record Result(Outcome outcome, String reason, List<Suite> suites, String stdout, String stderr,
		long durationMs, @JsonInclude(JsonInclude.Include.NON_NULL) String image) {

	public Result(Outcome outcome, String reason, List<Suite> suites, String stdout, String stderr, long durationMs) {
		this(outcome, reason, suites, stdout, stderr, durationMs, null);
	}

	public enum Outcome {
		COMPLETED, TIMEOUT, MEMORY_LIMIT, REJECTED
	}

	/** @param reason por qué no se contó; nulo si se contó */
	public record Suite(String suiteId, BigDecimal earned, BigDecimal max, int passedTests, int totalTests,
			@JsonInclude(JsonInclude.Include.NON_NULL) String reason) {

		public Suite(String suiteId, BigDecimal earned, BigDecimal max, int passedTests, int totalTests) {
			this(suiteId, earned, max, passedTests, totalTests, null);
		}
	}

	/** Un trabajo que no se corre: sin suites ni salida. */
	public static Result rejected(String reason) {
		return new Result(Outcome.REJECTED, reason, List.of(), null, null, 0);
	}
}
