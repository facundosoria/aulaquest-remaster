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
 * @param image    la imagen en la que corrió ({@code sha256:…}), o {@code null} si el worker no la dijo
 */
public record GradingJobView(UUID jobId, String requester, String requestKey, UUID studentId, GradingProfile profile,
		JobStatus status, Outcome outcome, String reason, List<SuiteResult> suites, String stdout, String stderr,
		int attempts, Instant queuedAt, Instant startedAt, Instant finishedAt, String image) {

	public GradingJobView(UUID jobId, String requester, String requestKey, UUID studentId, GradingProfile profile,
			JobStatus status, Outcome outcome, String reason, List<SuiteResult> suites, String stdout, String stderr,
			int attempts, Instant queuedAt, Instant startedAt, Instant finishedAt) {
		this(jobId, requester, requestKey, studentId, profile, status, outcome, reason, suites, stdout, stderr, attempts,
				queuedAt, startedAt, finishedAt, null);
	}
}
