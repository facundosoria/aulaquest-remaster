package com.aulaquest.grading.application;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.grading.domain.EntryStatus;
import com.aulaquest.grading.domain.GradingJob;
import com.aulaquest.grading.domain.QueueEntry;
import com.aulaquest.grading.domain.port.Jobs;
import com.aulaquest.grading.domain.port.QueueEntries;
import com.aulaquest.grading.domain.port.RowLocks;
import com.aulaquest.grading.domain.rules.ClaimLimits;
import com.aulaquest.grading.domain.rules.ClaimLimits.CheckedClaim;
import com.aulaquest.grading.domain.rules.Lease;
import com.aulaquest.grading.domain.rules.ResultLimits;
import com.aulaquest.grading.domain.rules.ResultLimits.CheckedResult;
import com.aulaquest.grading.domain.rules.ResultLimits.SuiteInput;
import com.aulaquest.grading.domain.rules.WarningBudget;
import com.aulaquest.grading.domain.rules.WarningThrottle;
import com.aulaquest.grading.spi.GradingProfile;
import com.aulaquest.grading.spi.GradingSources;
import com.aulaquest.grading.spi.Outcome;
import com.aulaquest.grading.spi.event.GradingFinished;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Lo que hace el worker (spec de {@code grading}, criterios 8 a 15): pedir trabajo, bajar el código y las pruebas,
 * mandar el resultado. La credencial ya la revisó {@code WorkerGate}; acá se revisa el lease, siempre con la entrada
 * bloqueada cuando se escribe.
 *
 * <p>El worker no tiene organización y el trabajo sí: cada operación mira primero, sin bloqueo, de qué organización es
 * la entrada (la cola es global) y recién ahí abre la transacción en esa organización. Lo que mira sin bloqueo solo
 * elige; lo que decide se relee bloqueado. Bloqueos, siempre en este orden: candado de la cola (solo al repartir),
 * entrada, trabajo; la hora se toma después del último.
 */
@Service
public class WorkerService {

	/** Cuántas organizaciones prueba un pedido de trabajo si la más vieja cambió entre mirar y bloquear. */
	static final int CLAIM_ROUNDS = 3;

	/** El tope de la versión que puede declarar un worker: admite una más nueva que la del monolito, no cualquier cosa. */
	static final int MAX_DECLARED_CONTRACT = 100;

	private static final Logger log = LoggerFactory.getLogger(WorkerService.class);

	private final Jobs jobs;
	private final QueueEntries entries;
	private final RowLocks locks;
	private final SourcesDirectory sources;
	private final ApplicationEventPublisher events;
	private final TransactionTemplate transaction;
	private final Clock clock;
	private final int minContract;
	private final WarningThrottle oldWorkers = new WarningThrottle();
	private final WarningBudget allWarnings = new WarningBudget();

	public WorkerService(Jobs jobs, QueueEntries entries, RowLocks locks, SourcesDirectory sources,
			ApplicationEventPublisher events, PlatformTransactionManager transactions, Clock clock,
			WorkerSettings settings) {
		this.jobs = jobs;
		this.entries = entries;
		this.locks = locks;
		this.sources = sources;
		this.events = events;
		this.transaction = new TransactionTemplate(transactions);
		this.clock = clock;
		this.minContract = settings.minWorkerContract();
	}

	/** Un trabajo tomado: lo que necesita el worker para correrlo, sin el alumno, la organización ni quién encoló. */
	public record Claim(UUID jobId, String lease, Instant leaseExpiresAt, GradingProfile profile, int timeoutSeconds,
			int memoryMb, String runPlan) {
	}

	public enum FileKind { SOURCE, TESTS }

	/** El resultado quedó guardado; {@code repeated} si ya estaba exactamente ese. */
	public record ResultReceipt(UUID jobId, boolean repeated) {
	}

	/** El resultado tal como llega en el cuerpo, antes de revisarlo. */
	public record ResultInput(String outcome, String reason, List<SuiteInput> suites, String stdout, String stderr,
			Long durationMs, String image) {
	}

	/**
	 * Le da al worker el trabajo en cola más viejo de sus perfiles, de cualquier organización, o vacío si no hay.
	 * Con el candado de la cola tomado: dos workers a la vez no reciben el mismo trabajo (criterio 9).
	 *
	 * <p>Un worker que declara un contrato menor que el mínimo configurado no recibe nada: el trabajo sigue en cola sin
	 * gastar una entrega, y queda avisado en el registro, porque si no el worker parece sano y la cola crece callada.
	 *
	 * @param contract la versión que declara el worker, de 1 a {@value #MAX_DECLARED_CONTRACT}, o {@code null} si no la
	 *                 dice: es 1
	 */
	public Optional<Claim> claim(String workerId, List<String> profiles, Integer contract) {
		CheckedClaim checked = ClaimLimits.check(workerId, profiles);
		int declared = contract == null ? 1 : contract;
		if (declared < 1 || declared > MAX_DECLARED_CONTRACT) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"La versión del contrato va de 1 a " + MAX_DECLARED_CONTRACT + ".");
		}
		if (declared < minContract) {
			warnOldContract(checked.workerId(), declared);
			return Optional.empty();
		}
		Optional<UUID> organization = entries
				.findFirstByStatusAndProfileInOrderByQueuedAtAscJobIdAsc(EntryStatus.QUEUED, checked.profiles())
				.map(QueueEntry::organizationId);
		for (int round = 0; round < CLAIM_ROUNDS && organization.isPresent(); round++) {
			UUID current = organization.get();
			ClaimRound result = TenantScope.call(current, () -> transaction.execute(status -> claimIn(current, checked)));
			if (result.claim() != null) {
				return Optional.of(result.claim());
			}
			organization = Optional.ofNullable(result.otherOrganization());
		}
		return Optional.empty();
	}

	private record ClaimRound(Claim claim, UUID otherOrganization) {
	}

	/** Un worker frenado pregunta cada 2 s: se avisa cada tanto por nombre, y con un tope entre todos. */
	private void warnOldContract(String workerId, int declared) {
		Instant now = now();
		if (!oldWorkers.due(workerId, now)) {
			return;
		}
		switch (allWarnings.take(now)) {
			case WARN -> log.warn("El worker {} declara la versión {} del contrato y se pide la {}: no se le da trabajo",
					workerId, declared, minContract);
			case MORE -> log.warn("Hay más workers con un contrato anterior a la versión {}: por {} minutos no se avisa de"
					+ " cada uno", minContract, WarningThrottle.EVERY.toMinutes());
			case NOTHING -> {
			}
		}
	}

	private ClaimRound claimIn(UUID organization, CheckedClaim checked) {
		locks.lockQueue();
		Optional<QueueEntry> oldest = locks.lockOldestQueued(checked.profiles());
		if (oldest.isEmpty()) {
			return new ClaimRound(null, null);
		}
		QueueEntry entry = oldest.get();
		if (!entry.organizationId().equals(organization)) {
			// Entre mirar y bloquear cambió la más vieja (otro worker, o un lease que venció y volvió): el trabajo
			// de otra organización se toma en una transacción de esa organización.
			return new ClaimRound(null, entry.organizationId());
		}
		GradingJob job = locks.lockJob(entry.jobId())
				.orElseThrow(() -> new IllegalStateException("La entrada " + entry.jobId() + " no tiene trabajo."));
		Instant now = now();
		Lease lease = Lease.issue(now, job.timeoutSeconds());
		int attempt = entry.take(lease, checked.workerId());
		job.start(attempt, now);
		return new ClaimRound(new Claim(job.id(), lease.token(), lease.expiresAt(), job.profile(), job.timeoutSeconds(),
				job.memoryMb(), job.runPlan()), null);
	}

	/**
	 * Si el lease presentado es el de ese trabajo: vigente, o el con el que se cerró (para responder igual al mismo
	 * resultado mandado otra vez). Lo pregunta {@code WorkerGate} en toda ruta de un trabajo; sin bloqueo, porque
	 * cada operación lo vuelve a revisar al bloquear.
	 */
	public boolean recognizes(UUID jobId, String leaseHash) {
		Instant now = now();
		return entries.findById(jobId)
				.filter(entry -> entry.holdsActiveLease(leaseHash, now) || entry.closedWithLease(leaseHash))
				.isPresent();
	}

	/**
	 * Abre el código o las pruebas del trabajo en {@code GradingSources} de quien encoló, sin transacción y en la
	 * organización del trabajo. Quien llama cierra el flujo. Lease que no vale: 404. Si la fuente falla: 502, y el
	 * trabajo sigue tomado hasta que vence su lease.
	 */
	public InputStream open(UUID jobId, String leaseHash, FileKind kind) {
		QueueEntry entry = entries.findById(jobId)
				.filter(found -> found.holdsActiveLease(leaseHash, now()))
				.orElseThrow(WorkerService::notFound);
		return TenantScope.call(entry.organizationId(), () -> {
			GradingJob job = jobs.findById(jobId).orElseThrow(WorkerService::notFound);
			GradingSources source = sources.find(job.requester()).orElseThrow(() -> unavailable(jobId, null));
			String ref = kind == FileKind.SOURCE ? job.sourceRef() : job.testsRef();
			InputStream stream;
			try {
				stream = source.open(ref);
			} catch (IOException | RuntimeException e) {
				throw unavailable(jobId, e);
			}
			if (stream == null) {
				throw unavailable(jobId, null);
			}
			return stream;
		});
	}

	/**
	 * El archivo pasó el tope mientras se copiaba: el trabajo queda {@code DONE} con {@code REJECTED} y
	 * {@code SOURCE_TOO_LARGE}, sin reintento, y se publica {@link GradingFinished} (criterio 11). Bloquea la entrada
	 * y el trabajo; si el lease ya no vale (venció o ya terminó), no hace nada y devuelve {@code false}.
	 */
	public boolean rejectTooLarge(UUID jobId, String leaseHash) {
		Optional<UUID> organization = entries.findById(jobId).map(QueueEntry::organizationId);
		if (organization.isEmpty()) {
			return false;
		}
		return TenantScope.call(organization.get(), () -> Boolean.TRUE.equals(transaction.execute(status -> {
			Optional<QueueEntry> entry = locks.lockEntry(jobId);
			Optional<GradingJob> job = entry.flatMap(found -> locks.lockJob(jobId));
			Instant now = now();
			if (job.isEmpty() || !entry.get().holdsActiveLease(leaseHash, now)) {
				return false;
			}
			job.get().reject(GradingJob.SOURCE_TOO_LARGE, now);
			entry.get().close(now);
			events.publishEvent(finished(job.get(), now));
			return true;
		})));
	}

	/**
	 * Guarda el resultado (criterios 12, 13 y 15). Se revisa entero antes de bloquear nada: uno fuera de los topes es
	 * 400 y el trabajo sigue {@code RUNNING}. Con el lease vigente, el trabajo queda {@code DONE} y se publica
	 * {@link GradingFinished}. Con el lease con el que se cerró: el mismo resultado es 200 sin cambios ni otro evento,
	 * otro es 409 {@code grading-job-closed}. Con cualquier otro lease, 404.
	 */
	public ResultReceipt submitResult(UUID jobId, String leaseHash, ResultInput input) {
		Outcome outcome = outcome(input.outcome());
		CheckedResult checked = ResultLimits.check(outcome.name(), outcome == Outcome.REJECTED, input.reason(),
				input.suites(), input.stdout(), input.stderr(), input.durationMs(), input.image());
		UUID organization = entries.findById(jobId).map(QueueEntry::organizationId)
				.orElseThrow(WorkerService::notFound);
		return TenantScope.call(organization, () -> transaction.execute(status -> {
			QueueEntry entry = locks.lockEntry(jobId).orElseThrow(WorkerService::notFound);
			GradingJob job = locks.lockJob(jobId).orElseThrow(WorkerService::notFound);
			Instant now = now();
			if (entry.holdsActiveLease(leaseHash, now)) {
				job.finish(outcome, checked, entry.workerId(), now);
				entry.close(now);
				events.publishEvent(finished(job, now));
				return new ResultReceipt(jobId, false);
			}
			if (entry.closedWithLease(leaseHash)) {
				if (job.finishedWith(checked.hash())) {
					return new ResultReceipt(jobId, true);
				}
				throw new ProblemException(ProblemType.GRADING_JOB_CLOSED,
						"El trabajo ya terminó con otro resultado.", Map.of("jobId", jobId));
			}
			throw notFound();
		}));
	}

	static GradingFinished finished(GradingJob job, Instant now) {
		return new GradingFinished(job.organizationId(), job.id(), job.requester(), job.requestKey(), job.status(),
				job.outcome(), now);
	}

	/** Solo por su nombre: lo que no es uno de los cuatro es 400. */
	private static Outcome outcome(String name) {
		return Arrays.stream(Outcome.values()).filter(value -> value.name().equals(name)).findFirst()
				.orElseThrow(() -> new ProblemException(ProblemType.VALIDATION_ERROR,
						"El resultado es COMPLETED, TIMEOUT, MEMORY_LIMIT o REJECTED."));
	}

	/** En microsegundos, como lo guarda PostgreSQL: el vencimiento dice lo mismo en la respuesta y en la base. */
	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}

	private static ProblemException notFound() {
		return new ProblemException(ProblemType.NOT_FOUND, "No hay un trabajo con ese lease.");
	}

	private static ProblemException unavailable(UUID jobId, Exception cause) {
		log.warn("No se pudo abrir un archivo del trabajo {}", jobId, cause);
		return new ProblemException(ProblemType.GRADING_SOURCE_UNAVAILABLE,
				"No se pudo conseguir el archivo del trabajo; se vuelve a intentar cuando venza el lease.");
	}
}
