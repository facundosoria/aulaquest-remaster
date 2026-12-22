package com.aulaquest.grading.application;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import com.aulaquest.grading.domain.GradingJob;
import com.aulaquest.grading.domain.port.Jobs;
import com.aulaquest.grading.spi.GradingProfile;
import com.aulaquest.grading.spi.JobStatus;
import com.aulaquest.grading.spi.Outcome;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.page.Pages;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lo que ve el personal (criterio 17): los perfiles y los trabajos de su organización. Los trabajos salen de la
 * organización del hilo, que es la de la sesión: {@code grading_job} es {@code @TenantId} y no hay otro filtro que
 * mantener (criterio 18). Sin la salida ni las suites: eso lo ve el docente en {@code practical}, como nota.
 */
@Service
public class GradingStaffService {

	/** Los más nuevos primero; el id desempata. */
	static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("queuedAt"), Sort.Order.desc("id"));

	private final Jobs jobs;

	public GradingStaffService(Jobs jobs) {
		this.jobs = jobs;
	}

	public record ProfileSummary(String key, double cpus, int pids, int minTimeoutSeconds, int defaultTimeoutSeconds,
			int maxTimeoutSeconds, int minMemoryMb, int defaultMemoryMb, int maxMemoryMb) {
	}

	public record JobSummary(UUID id, String requester, String requestKey, UUID studentId, String profile,
			JobStatus status, Outcome outcome, String reason, int attempts, Instant queuedAt, Instant startedAt,
			Instant finishedAt) {
	}

	/** Los que se ofrecen. */
	public List<ProfileSummary> profiles() {
		return Arrays.stream(GradingProfile.values())
				.filter(GradingProfile::isOffered)
				.map(p -> new ProfileSummary(p.key(), p.cpus(), p.pids(), p.minTimeoutSeconds(), p.defaultTimeoutSeconds(),
						p.maxTimeoutSeconds(), p.minMemoryMb(), p.defaultMemoryMb(), p.maxMemoryMb()))
				.toList();
	}

	/** @param status nulo para todos */
	@Transactional(readOnly = true)
	public PageResponse<JobSummary> jobs(JobStatus status, int page, int size) {
		Pageable request = Pages.request(page, size, NEWEST_FIRST);
		Page<GradingJob> found = status == null ? jobs.findAllBy(request) : jobs.findByStatus(status, request);
		return PageResponse.of(found, GradingStaffService::summary);
	}

	private static JobSummary summary(GradingJob job) {
		return new JobSummary(job.id(), job.requester(), job.requestKey(), job.studentId(), job.profile().key(),
				job.status(), job.outcome(), job.reason(), job.attempts(), job.queuedAt(), job.startedAt(),
				job.finishedAt());
	}
}
