package com.aulaquest.grading.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.grading.domain.EntryStatus;
import com.aulaquest.grading.domain.GradingJob;
import com.aulaquest.grading.domain.QueueEntry;
import com.aulaquest.grading.domain.port.QueueEntries;
import com.aulaquest.grading.domain.port.RowLocks;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Vence los leases (criterio 14): un trabajo tomado cuyo lease pasó vuelve a la cola la primera vez y queda
 * {@code INFRA_FAILED} la segunda, con {@code GradingFinished}. Hasta {@value #BATCH} por pasada, los que vencieron
 * antes primero; cada uno en su transacción, en la organización del trabajo, con la entrada y el trabajo bloqueados y
 * releídos (el resultado del worker pudo llegar mientras tanto). Un error en uno se registra y no frena a los demás.
 *
 * <p>No toma el candado de la cola: devolver un trabajo no es admitir uno nuevo, y el candado es para encolar y
 * repartir ({@code grading/plan.md}, "Enfoque"). La hora de la pasada elige qué mirar; cada uno se decide con la hora
 * de después de sus bloqueos, que nunca es anterior a la de la pasada.
 */
@Service
public class LeaseExpirySweep {

	static final int BATCH = 100;

	private static final Logger log = LoggerFactory.getLogger(LeaseExpirySweep.class);

	private final QueueEntries entries;
	private final RowLocks locks;
	private final ApplicationEventPublisher events;
	private final TransactionTemplate transaction;
	private final Clock clock;

	public LeaseExpirySweep(QueueEntries entries, RowLocks locks, ApplicationEventPublisher events,
			PlatformTransactionManager transactions, Clock clock) {
		this.entries = entries;
		this.locks = locks;
		this.events = events;
		this.transaction = new TransactionTemplate(transactions);
		this.clock = clock;
	}

	/** @return cuántos venció: devueltos a la cola más cerrados */
	public int expire(Instant at) {
		Instant pass = at.truncatedTo(ChronoUnit.MICROS);
		List<QueueEntry> expired = entries
				.findTop100ByStatusAndLeaseExpiresAtLessThanEqualOrderByLeaseExpiresAtAscJobIdAsc(EntryStatus.RUNNING, pass);
		int done = 0;
		for (QueueEntry candidate : expired) {
			UUID jobId = candidate.jobId();
			try {
				Boolean one = TenantScope.call(candidate.organizationId(),
						() -> transaction.execute(status -> expireOne(jobId, pass)));
				if (Boolean.TRUE.equals(one)) {
					done++;
				}
			} catch (RuntimeException e) {
				log.error("No se pudo vencer el lease del trabajo {}", jobId, e);
			}
		}
		return done;
	}

	private boolean expireOne(UUID jobId, Instant pass) {
		Optional<QueueEntry> entry = locks.lockEntry(jobId);
		Optional<GradingJob> job = entry.flatMap(found -> locks.lockJob(jobId));
		Instant locked = clock.instant().truncatedTo(ChronoUnit.MICROS);
		Instant now = locked.isAfter(pass) ? locked : pass;
		if (job.isEmpty() || !entry.get().isExpired(now)) {
			return false;
		}
		if (entry.get().expire(now)) {
			job.get().requeue();
		} else {
			job.get().failInfrastructure(now);
			events.publishEvent(WorkerService.finished(job.get(), now));
		}
		return true;
	}
}
