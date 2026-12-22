package com.aulaquest.grader.job;

import java.math.BigDecimal;
import java.util.List;

/** El cuerpo de {@code POST /jobs/{jobId}/result}: los nombres son los del monolito, que rechaza cualquier otro. */
public record Result(Outcome outcome, String reason, List<Suite> suites, String stdout, String stderr,
		long durationMs) {

	public enum Outcome {
		COMPLETED, TIMEOUT, MEMORY_LIMIT, REJECTED
	}

	public record Suite(String suiteId, BigDecimal earned, BigDecimal max, int passedTests, int totalTests) {
	}

	/** Un trabajo que no se corre: sin suites ni salida. */
	public static Result rejected(String reason) {
		return new Result(Outcome.REJECTED, reason, List.of(), null, null, 0);
	}
}
