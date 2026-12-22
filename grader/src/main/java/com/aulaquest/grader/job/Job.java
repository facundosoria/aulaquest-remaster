package com.aulaquest.grader.job;

import java.time.Instant;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

/**
 * Un trabajo tomado: el {@code ClaimResponse} del monolito ({@code backend/.../grading/api/WorkerController.java}).
 *
 * @param runPlan un objeto JSON que el worker lee al correr
 */
public record Job(UUID jobId, Lease lease, Instant leaseExpiresAt, String profile, Limits limits, JsonNode runPlan) {

	/** @param unknown vino además un límite que este worker no conoce, y por eso no puede cumplir */
	public record Limits(double cpus, int pids, int timeoutSeconds, int memoryMb, boolean unknown) {

		public Limits(double cpus, int pids, int timeoutSeconds, int memoryMb) {
			this(cpus, pids, timeoutSeconds, memoryMb, false);
		}
	}
}
