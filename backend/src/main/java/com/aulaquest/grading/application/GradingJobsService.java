package com.aulaquest.grading.application;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.grading.domain.port.Jobs;
import com.aulaquest.grading.spi.GradingJobView;
import com.aulaquest.grading.spi.GradingJobs;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Los trabajos de la organización del hilo, para otros módulos. Uno ajeno, o sin organización, es vacío. */
@Service
public class GradingJobsService implements GradingJobs {

	private final Jobs jobs;

	public GradingJobsService(Jobs jobs) {
		this.jobs = jobs;
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<GradingJobView> find(UUID jobId) {
		if (jobId == null) {
			return Optional.empty();
		}
		return jobs.findById(jobId).map(JobViews::of);
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<GradingJobView> findByKey(String requester, String requestKey) {
		if (requester == null || requestKey == null) {
			return Optional.empty();
		}
		return jobs.findByRequesterAndRequestKey(requester, requestKey).map(JobViews::of);
	}
}
