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

	public record Limits(double cpus, int pids, int timeoutSeconds, int memoryMb) {
	}
}
