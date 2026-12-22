package com.aulaquest.grading.spi.event;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.grading.spi.JobStatus;
import com.aulaquest.grading.spi.Outcome;

/**
 * Un trabajo terminó: {@code DONE} (con {@code outcome}) o {@code INFRA_FAILED} (sin él). Sale una sola vez por
 * trabajo.
 */
public record GradingFinished(UUID organizationId, UUID jobId, String requester, String requestKey, JobStatus status,
		Outcome outcome, Instant occurredAt) {
}
