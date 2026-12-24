package com.aulaquest.grader.job;

import java.time.Instant;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

/**
 * Un trabajo tomado: el {@code ClaimResponse} del monolito ({@code backend/.../grading/api/WorkerController.java}).
 *
 * @param runPlan  un objeto JSON que el worker lee al correr
 * @param contract la versión del contrato que dijo el monolito; 1 si no dijo ninguna
 */
public record Job(UUID jobId, Lease lease, Instant leaseExpiresAt, String profile, Limits limits, JsonNode runPlan,
		int contract) {

	/** Desde esta versión el monolito acepta la imagen, los motivos de cada suite y {@code KILLED_AFTER_START}. */
	public static final int REASONS_CONTRACT = 2;

	public Job(UUID jobId, Lease lease, Instant leaseExpiresAt, String profile, Limits limits, JsonNode runPlan) {
		this(jobId, lease, leaseExpiresAt, profile, limits, runPlan, 1);
	}

	public boolean takesReasons() {
		return contract >= REASONS_CONTRACT;
	}

	/** @param unknown vino además un límite que este worker no conoce, y por eso no puede cumplir */
	public record Limits(double cpus, int pids, int timeoutSeconds, int memoryMb, boolean unknown) {

		public Limits(double cpus, int pids, int timeoutSeconds, int memoryMb) {
			this(cpus, pids, timeoutSeconds, memoryMb, false);
		}
	}
}
