package com.aulaquest.practical.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.grading.spi.GradingJobView;
import com.aulaquest.grading.spi.GradingJobs;
import com.aulaquest.grading.spi.GradingQueue;
import com.aulaquest.grading.spi.GradingRequest;
import com.aulaquest.grading.spi.JobStatus;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.practical.domain.PracticalContent;
import com.aulaquest.practical.domain.ReferenceRun;
import com.aulaquest.practical.domain.ReferenceRunStatus;
import com.aulaquest.practical.domain.port.Contents;
import com.aulaquest.practical.domain.port.ReferenceRuns;
import com.aulaquest.practical.domain.port.RowLocks;
import com.aulaquest.practical.domain.rules.ContentVersion;
import com.aulaquest.practical.domain.rules.RunPlan;
import com.aulaquest.practical.domain.rules.SourceRef;
import com.aulaquest.practical.spi.PracticalProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Pedir la prueba de la solución y encolar sus trabajos ({@code grading-confianza/plan.md}, "practical: prueba de la
 * solución"). Quién puede pedirla lo revisa quien llama. Orden de bloqueos: contenido, prueba, cola.
 */
@Service
public class ReferenceRunService {

	/** El {@code requester} de {@code practical} en {@code grading}. */
	public static final String REQUESTER = "practical";
	static final int MAX_PER_HOUR = 10;
	static final int MAX_QUEUED = 5;
	static final int HOUR_RETRY_AFTER_SECONDS = 600;
	static final int QUEUED_RETRY_AFTER_SECONDS = 60;

	private final Contents contents;
	private final ReferenceRuns runs;
	private final RowLocks locks;
	private final GradingQueue queue;
	private final GradingJobs jobs;
	private final TransactionTemplate transaction;
	private final Clock clock;

	public ReferenceRunService(Contents contents, ReferenceRuns runs, RowLocks locks, GradingQueue queue,
			GradingJobs jobs, PlatformTransactionManager transactions, Clock clock) {
		this.contents = contents;
		this.runs = runs;
		this.locks = locks;
		this.queue = queue;
		this.jobs = jobs;
		this.transaction = new TransactionTemplate(transactions);
		this.clock = clock;
	}

	/**
	 * La pide una persona: para publicar, o un control si el desafío ya está publicado. Con una en curso para la misma
	 * versión devuelve esa; la de una versión anterior queda reemplazada.
	 *
	 * @throws ProblemException 409 sin verificar; 429 {@code reference-busy} o {@code grading-queue-full}, y entonces no
	 *         queda nada
	 */
	public ReferenceRun request(UUID challengeId, UUID personId) {
		Objects.requireNonNull(personId);
		return transaction.execute(status -> {
			PracticalContent content = locks.lockContent(challengeId)
					.orElseThrow(() -> new ProblemException(ProblemType.CONFLICT, "El desafío no tiene contenido."));
			ContentVersion version = currentVersion(content).orElseThrow(
					() -> new ProblemException(ProblemType.CONFLICT, "Primero hay que verificar la plantilla."));
			Optional<ReferenceRun> queued = runs.findQueued(challengeId)
					.flatMap(run -> locks.lockReferenceRun(run.id()))
					.filter(run -> run.status() == ReferenceRunStatus.QUEUED);
			Instant now = now();
			if (queued.isPresent()) {
				ReferenceRun current = queued.get();
				if (current.version().equals(version)) {
					return current;
				}
				// Antes de insertar la nueva: hay una sola en cola por desafío.
				current.supersede(now);
				runs.saveAndFlush(current);
			}
			ReferenceRun run = content.isFrozen() ? ReferenceRun.control(challengeId, version, personId, now, now)
					: ReferenceRun.publish(challengeId, version, personId, now);
			run = runs.saveAndFlush(run);
			submit(run, content);
			// Después de encolar: el candado de la cola ordena los pedidos de distintos desafíos.
			checkQuota(challengeId, now);
			return run;
		});
	}

	/** Encola el trabajo vigente de una prueba bloqueada. Con la cola llena lanza, y la transacción se deshace. */
	void submit(ReferenceRun run, PracticalContent content) {
		queue.submit(new GradingRequest(REQUESTER, run.requestKey(), null, content.profile(), content.timeoutSeconds(),
				content.memoryMb(), SourceRef.referenceSource(run.id()).format(),
				SourceRef.referenceTests(run.id()).format(), RunPlan.referenceJson(content.suites())));
		run.enqueued();
	}

	/** La versión que vale ahora: la congelada o, sin publicar, la verificada; vacío si no hay ninguna. */
	static Optional<ContentVersion> currentVersion(PracticalContent content) {
		String main = content.isFrozen() ? content.frozenMainSha() : content.verifiedMainSha();
		if (main == null) {
			return Optional.empty();
		}
		return Optional.of(new ContentVersion(main,
				content.isFrozen() ? content.frozenTestsSha() : content.verifiedTestsSha(),
				ContentVersion.planHash(content.templateOwner(), content.templateName(), content.profile(),
						content.timeoutSeconds(), content.memoryMb(), content.suites())));
	}

	private void checkQuota(UUID challengeId, Instant now) {
		if (runs.countByChallengeIdAndRequestedByIsNotNullAndCreatedAtAfter(challengeId,
				now.minus(1, ChronoUnit.HOURS)) > MAX_PER_HOUR) {
			throw busy("Hasta " + MAX_PER_HOUR + " pruebas por hora en un desafío.", HOUR_RETRY_AFTER_SECONDS);
		}
		if (unfinished() > MAX_QUEUED) {
			throw busy("Hasta " + MAX_QUEUED + " pruebas en curso en la organización.", QUEUED_RETRY_AFTER_SECONDS);
		}
	}

	/**
	 * Lo que las personas de la organización tienen sin terminar: las pruebas en cola y las reemplazadas cuyo trabajo
	 * sigue en la cola de corrección, que es una sola para toda la instalación. Deja de contar cuando el trabajo termina,
	 * falla o vence. Se miran las últimas 100 reemplazadas: los trabajos se toman en orden de llegada, así que una más
	 * vieja ya terminó.
	 */
	private long unfinished() {
		return runs.countByStatusAndRequestedByIsNotNull(ReferenceRunStatus.QUEUED) + runs
				.findTop100ByStatusAndRequestedByIsNotNullOrderByFinishedAtDescIdDesc(ReferenceRunStatus.SUPERSEDED)
				.stream()
				.filter(run -> jobs.findByKey(REQUESTER, run.requestKey())
						.map(GradingJobView::status)
						.filter(status -> status == JobStatus.QUEUED || status == JobStatus.RUNNING)
						.isPresent())
				.count();
	}

	private static ProblemException busy(String detail, int retryAfterSeconds) {
		return new ProblemException(PracticalProblem.REFERENCE_BUSY, detail,
				Map.of("retryAfterSeconds", retryAfterSeconds));
	}

	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}
}
