package com.aulaquest.grading.spi;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Un trabajo y, si terminó, su resultado crudo.
 *
 * @param outcome  solo con {@code DONE}
 * @param reason   solo con {@code REJECTED}: un código ({@code SOURCE_TOO_LARGE})
 * @param suites   vacío hasta que termina
 * @param stdout   hasta 64 KiB en UTF-8, o {@code null}
 * @param attempts cuántas veces lo tomó un worker (0 a 2)
 */
public record GradingJobView(UUID jobId, String requester, String requestKey, UUID studentId, GradingProfile profile,
		JobStatus status, Outcome outcome, String reason, List<SuiteResult> suites, String stdout, String stderr,
		int attempts, Instant queuedAt, Instant startedAt, Instant finishedAt) {
}
