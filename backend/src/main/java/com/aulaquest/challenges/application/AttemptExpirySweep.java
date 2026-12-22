package com.aulaquest.challenges.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import com.aulaquest.challenges.domain.port.Attempts;
import com.aulaquest.challenges.domain.port.RowLocks;
import com.aulaquest.challenges.spi.AttemptStatus;
import com.aulaquest.challenges.spi.ClosedBy;
import com.aulaquest.identity.spi.OrganizationDirectory;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Cierra los intentos abiertos que pasaron su hora, con lo guardado ({@code closedBy = EXPIRY}): en cada
 * organización activa, hasta {@value #BATCH} por pasada, uno por transacción y con los mismos bloqueos
 * que la entrega (resultado, intento). Un error en uno se registra y no frena a los demás.
 *
 * <p>No toma los intentos en corrección: ni la consulta los trae ni, si la corrección se pidió entre la consulta
 * y el bloqueo, los cierra. Si el contenido de un vencido contesta que la nota todavía no está, el intento queda
 * en corrección y no cuenta como cerrado.
 *
 * <p>La hora de la pasada elige qué intentos mirar; cada uno se decide y se cierra con la hora de después de
 * sus bloqueos, que nunca es anterior a la de la pasada: si esperó la fila, el cierre no queda con una hora
 * anterior a lo que hizo quien la tenía.
 */
@Service
public class AttemptExpirySweep {

	static final int BATCH = 100;

	private static final Logger log = LoggerFactory.getLogger(AttemptExpirySweep.class);

	private final OrganizationDirectory organizations;
	private final Attempts attempts;
	private final RowLocks locks;
	private final AttemptCloser closer;
	private final TransactionTemplate transaction;
	private final Clock clock;

	public AttemptExpirySweep(OrganizationDirectory organizations, Attempts attempts, RowLocks locks,
			AttemptCloser closer, PlatformTransactionManager transactions, Clock clock) {
		this.organizations = organizations;
		this.attempts = attempts;
		this.locks = locks;
		this.closer = closer;
		this.transaction = new TransactionTemplate(transactions);
		this.clock = clock;
	}

	/** @return cuántos cerró en todas las organizaciones; los que quedaron en corrección no cuentan */
	public int closeExpired(Instant at) {
		// En microsegundos, como lo guarda PostgreSQL: el cierre dice lo mismo en la respuesta y en la base.
		Instant now = at.truncatedTo(ChronoUnit.MICROS);
		int closed = 0;
		for (UUID organization : organizations.activeIds()) {
			try {
				closed += TenantScope.call(organization, () -> closeExpiredInOrganization(now));
			} catch (RuntimeException e) {
				log.error("No se pudo recorrer los intentos vencidos de la organización {}", organization, e);
			}
		}
		return closed;
	}

	private int closeExpiredInOrganization(Instant now) {
		List<UUID> expired = transaction.execute(status -> attempts.findExpiredIds(AttemptStatus.OPEN, now,
				PageRequest.of(0, BATCH)));
		int closed = 0;
		for (UUID attemptId : expired) {
			try {
				if (Boolean.TRUE.equals(transaction.execute(status -> closeOne(attemptId, now)))) {
					closed++;
				}
			} catch (RuntimeException e) {
				log.error("No se pudo cerrar el intento vencido {}", attemptId, e);
			}
		}
		return closed;
	}

	/** Relee con los bloqueos: la entrega del alumno pudo cerrarlo, o dejarlo en corrección, mientras tanto. */
	private boolean closeOne(UUID attemptId, Instant pass) {
		return attempts.findById(attemptId)
				.flatMap(found -> locks.lockResult(found.challengeId(), found.studentId()))
				.flatMap(result -> locks.lockAttempt(attemptId).map(attempt -> {
					Instant locked = clock.instant().truncatedTo(ChronoUnit.MICROS);
					Instant now = locked.isAfter(pass) ? locked : pass;
					if (!attempt.isExpiredAt(now)) {
						return false;
					}
					closer.close(result, attempt, ClosedBy.EXPIRY, now);
					return !attempt.isOpen();
				}))
				.orElse(false);
	}
}
