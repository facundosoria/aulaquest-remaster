package com.aulaquest.grading.application;

import com.aulaquest.grading.domain.GradingJob;
import com.aulaquest.grading.spi.GradingJobView;
import com.aulaquest.grading.spi.SuiteResult;

/** El trabajo como lo ven otros módulos y el personal: sin la entity. */
final class JobViews {

	private JobViews() {
	}

	static GradingJobView of(GradingJob job) {
		return new GradingJobView(job.id(), job.requester(), job.requestKey(), job.studentId(), job.profile(),
				job.status(), job.outcome(), job.reason(),
				job.suites().stream()
						.map(s -> new SuiteResult(s.suiteId(), s.earned(), s.max(), s.passedTests(), s.totalTests(),
								s.reason()))
						.toList(),
				job.stdout(), job.stderr(), job.attempts(), job.queuedAt(), job.startedAt(), job.finishedAt(), job.image());
	}
}
