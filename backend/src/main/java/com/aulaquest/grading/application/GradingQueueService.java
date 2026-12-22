package com.aulaquest.grading.application;

import java.time.Clock;
import java.time.Instant;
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
import com.aulaquest.grading.domain.rules.RequestLimits;
import com.aulaquest.grading.domain.rules.RequestLimits.CheckedRequest;
import com.aulaquest.grading.spi.GradingQueue;
import com.aulaquest.grading.spi.GradingRequest;
import com.aulaquest.grading.spi.GradingTicket;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Encolar (spec de {@code grading}, criterios 1 a 6). Revisa los topes, toma el candado de la cola, mira si la clave
 * ya existe y recién ahí cuenta los cupos y crea el trabajo y su entrada. Con el candado tomado hasta el final de la
 * transacción de quien encola, dos pedidos a la vez van de a uno: el segundo ve el trabajo del primero (la clave, el
 * cupo) y la hora se toma después de esperar.
 *
 * <p>Cupos del viejo, en el mismo orden ({@code services/sandbox/api/.../executions/adapter/SourceAdmissionGuard.java:68-77}):
 * primero el del alumno, 3 trabajos sin terminar en la organización
 * ({@code services/sandbox/api/src/main/resources/application.properties:241}, 60 s de espera sugerida, {@code :243});
 * después el de la instalación, 100 trabajos esperando worker ({@code :247}, solo los {@code QUEUED} como el viejo,
 * {@code DefaultQueueDepthPolicy.java:66}; 30 s, {@code :249}). Un pedido sin alumno solo cuenta en el segundo.
 */
@Service
public class GradingQueueService implements GradingQueue {

	public static final int MAX_UNFINISHED_PER_STUDENT = 3;
	public static final int MAX_QUEUED = 100;
	static final int STUDENT_RETRY_AFTER_SECONDS = 60;
	static final int QUEUE_RETRY_AFTER_SECONDS = 30;

	private final Jobs jobs;
	private final QueueEntries entries;
	private final RowLocks locks;
	private final SourcesDirectory sources;
	private final Clock clock;

	public GradingQueueService(Jobs jobs, QueueEntries entries, RowLocks locks, SourcesDirectory sources, Clock clock) {
		this.jobs = jobs;
		this.entries = entries;
		this.locks = locks;
		this.sources = sources;
		this.clock = clock;
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public GradingTicket submit(GradingRequest request) {
		if (request == null) {
			throw new IllegalArgumentException("Falta el pedido.");
		}
		UUID organizationId = TenantScope.current()
				.orElseThrow(() -> new IllegalStateException("Encolar pide una organización en el hilo."));
		CheckedRequest checked = RequestLimits.check(request.requester(), request.requestKey(), request.studentId(),
				request.profile(), request.timeoutSeconds(), request.memoryMb(), request.sourceRef(),
				request.testsRef(), request.runPlanJson());
		sources.require(checked.requester());

		locks.lockQueue();
		Optional<GradingJob> existing = jobs.findByRequesterAndRequestKey(checked.requester(), checked.requestKey());
		if (existing.isPresent()) {
			if (!existing.get().requestHash().equals(checked.hash())) {
				throw new ProblemException(ProblemType.GRADING_REQUEST_MISMATCH,
						"La clave del pedido ya se usó con otros datos.", Map.of("jobId", existing.get().id()));
			}
			return new GradingTicket(existing.get().id(), true);
		}
		if (checked.studentId() != null && entries.countByOrganizationIdAndStudentIdAndStatusIn(organizationId,
				checked.studentId(), List.of(EntryStatus.QUEUED, EntryStatus.RUNNING)) >= MAX_UNFINISHED_PER_STUDENT) {
			throw new ProblemException(ProblemType.GRADING_BUSY,
					"Ya hay " + MAX_UNFINISHED_PER_STUDENT + " correcciones en curso de este alumno.",
					Map.of("retryAfterSeconds", STUDENT_RETRY_AFTER_SECONDS, "limit", MAX_UNFINISHED_PER_STUDENT));
		}
		if (entries.countByStatus(EntryStatus.QUEUED) >= MAX_QUEUED) {
			throw new ProblemException(ProblemType.GRADING_QUEUE_FULL, "La cola de corrección está llena.",
					Map.of("retryAfterSeconds", QUEUE_RETRY_AFTER_SECONDS, "limit", MAX_QUEUED));
		}
		Instant now = clock.instant();
		GradingJob job = jobs.saveAndFlush(new GradingJob(checked, now));
		entries.saveAndFlush(new QueueEntry(job.id(), organizationId, checked.studentId(), checked.profile(), now));
		return new GradingTicket(job.id(), false);
	}
}
