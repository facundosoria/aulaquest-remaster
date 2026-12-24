package com.aulaquest.practical.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.aulaquest.grading.spi.GradingJobView;
import com.aulaquest.grading.spi.GradingJobs;
import com.aulaquest.grading.spi.JobStatus;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.practical.domain.PracticalContent;
import com.aulaquest.practical.domain.ReferenceRun;
import com.aulaquest.practical.domain.ReferenceRunPurpose;
import com.aulaquest.practical.domain.ReferenceRunStatus;
import com.aulaquest.practical.domain.port.ReferenceRuns;
import com.aulaquest.practical.domain.port.RowLocks;
import com.aulaquest.practical.domain.rules.CountCheck;
import com.aulaquest.practical.domain.rules.PlanSuite;
import com.aulaquest.practical.domain.rules.ReferenceVerdict;
import com.aulaquest.practical.domain.rules.ReferenceVerdict.Round;
import com.aulaquest.practical.domain.rules.ReferenceVerdict.Status;
import com.aulaquest.practical.domain.rules.ReferenceVerdict.Verdict;
import com.aulaquest.practical.domain.rules.SourceRef;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Hace avanzar una prueba de la solución con lo que hay en la base: el aviso de {@code grading} y el barrido llaman a lo
 * mismo, así que repetir o perder un aviso no cambia nada. Leer el resultado y encolar el trabajo siguiente van en
 * transacciones separadas: con la cola llena se deshace solo el encolado, y la prueba queda por encolar.
 */
@Service
public class ReferenceRunProgress {

	/** Entre las dos corridas de un control. */
	static final Duration SECOND_CONTROL_WAIT = Duration.ofMinutes(10);
	static final String GRADER_FAILED = "GRADER_FAILED";

	private static final Logger log = LoggerFactory.getLogger(ReferenceRunProgress.class);

	private final ReferenceRuns runs;
	private final RowLocks locks;
	private final GradingJobs jobs;
	private final ReferenceRunService service;
	private final TransactionTemplate transaction;
	private final Clock clock;

	public ReferenceRunProgress(ReferenceRuns runs, RowLocks locks, GradingJobs jobs, ReferenceRunService service,
			PlatformTransactionManager transactions, Clock clock) {
		this.runs = runs;
		this.locks = locks;
		this.jobs = jobs;
		this.service = service;
		this.transaction = new TransactionTemplate(transactions);
		// El aviso llega después del commit de grading: hace falta una transacción nueva.
		this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		this.clock = clock;
	}

	/** En la organización del hilo: lee el trabajo que terminó, si hay, y encola el siguiente, si toca. */
	public void advance(UUID runId, Instant pass) {
		transaction.executeWithoutResult(status -> read(runId, pass));
		try {
			transaction.executeWithoutResult(status -> enqueue(runId, pass));
		}
		catch (ProblemException e) {
			if (e.type() != ProblemType.GRADING_QUEUE_FULL) {
				throw e;
			}
			log.debug("Cola llena: la prueba {} se encola después", runId);
		}
	}

	private record Locked(PracticalContent content, ReferenceRun run, Instant now) {
	}

	/**
	 * Bloquea el contenido y la prueba. {@code null} si no hay nada que hacer, o si la prueba era de otra versión del
	 * contenido: entonces queda reemplazada y no se mira su resultado.
	 */
	private Locked lock(UUID runId, Instant pass) {
		ReferenceRun found = runs.findById(runId).orElse(null);
		if (found == null || found.status() != ReferenceRunStatus.QUEUED) {
			return null;
		}
		PracticalContent content = locks.lockContent(found.challengeId()).orElseThrow();
		ReferenceRun run = locks.lockReferenceRun(runId).orElseThrow();
		if (run.status() != ReferenceRunStatus.QUEUED) {
			return null;
		}
		Instant locked = clock.instant().truncatedTo(ChronoUnit.MICROS);
		Instant now = locked.isAfter(pass) ? locked : pass;
		if (!ReferenceRunService.currentVersion(content).map(run.version()::equals).orElse(false)) {
			run.supersede(now);
			return null;
		}
		return new Locked(content, run, now);
	}

	private void enqueue(UUID runId, Instant pass) {
		Locked locked = lock(runId, pass);
		if (locked != null && locked.run().nextJobAt() != null && !locked.run().nextJobAt().isAfter(locked.now())) {
			service.submit(locked.run(), locked.content());
		}
	}

	private void read(UUID runId, Instant pass) {
		Locked locked = lock(runId, pass);
		if (locked == null || locked.run().nextJobAt() != null) {
			return;
		}
		ReferenceRun run = locked.run();
		Instant now = locked.now();
		GradingJobView job = jobs.findByKey(ReferenceRunService.REQUESTER, run.requestKey()).orElse(null);
		if (job == null || (job.status() != JobStatus.DONE && job.status() != JobStatus.INFRA_FAILED)) {
			return;
		}
		List<PlanSuite> plan = locked.content().suites();
		Round round = ReferenceVerdict.round(job.status(), job.outcome(), job.reason(), plan, job.suites(),
				job.image());
		// Si el reloj del servidor retrocedió durante la corrida, sus horas no sirven: como una falla de la máquina.
		boolean clockWentBack = job.status() == JobStatus.DONE && job.finishedAt().isBefore(job.startedAt());
		if (round instanceof Round.MachineFailure || clockWentBack) {
			if (run.jobCount() < SourceRef.MAX_JOBS) {
				run.nextJob(run.requestKey(), now);
			}
			else {
				run.fail(CountCheck.KILLED_AFTER_START.equals(job.reason()) ? CountCheck.KILLED_AFTER_START
						: GRADER_FAILED, now);
			}
			return;
		}
		decide(run, job, plan, round, now);
	}

	private static void decide(ReferenceRun run, GradingJobView job, List<PlanSuite> plan, Round round, Instant now) {
		// Lo anotado de la vuelta anterior, antes de que esta lo pise.
		String previousImage = run.image();
		Map<String, Integer> previousCounts = run.suiteCounts();
		Set<String> planned = plan.stream().map(PlanSuite::id).collect(Collectors.toSet());
		run.ran(run.requestKey(), job.outcome(), job.image(),
				job.suites().stream().filter(suite -> planned.contains(suite.suiteId()))
						.map(suite -> new ReferenceRun.SuiteRun(suite.suiteId(), suite.passedTests(),
								suite.totalTests(), suite.reason()))
						.toList(),
				round instanceof Round.Approved approved ? approved.counts() : Map.of(), job.startedAt(),
				job.finishedAt());

		Verdict verdict;
		if (run.purpose() == ReferenceRunPurpose.CONTROL) {
			verdict = ReferenceVerdict.control(run.round(), round);
		}
		else if (round instanceof Round.NotApproved notApproved) {
			verdict = new Verdict(Status.NOT_PASSED, notApproved.reason());
		}
		else if (run.round() == 1) {
			run.nextRound(now);
			return;
		}
		else {
			verdict = ReferenceVerdict.publish(new Round.Approved(previousImage, previousCounts),
					(Round.Approved) round, run.round() == 3);
		}
		switch (verdict.status()) {
			case PASSED -> run.pass(now);
			case NOT_PASSED -> run.notPass(verdict.reason(), now);
			case FAILED -> run.fail(verdict.reason(), now);
			case SECOND_ROUND -> run.nextRound(now.plus(SECOND_CONTROL_WAIT));
			case REPEAT_FIRST -> run.nextRound(now);
		}
	}
}
