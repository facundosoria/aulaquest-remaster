package com.aulaquest.platform.infrastructure.mail;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.time.Instant;

import com.aulaquest.platform.domain.MailOutboxEntry;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.Repository;

/** La bandeja de salida. Sin filtro por organización: es global. */
interface MailOutboxRepository extends Repository<MailOutboxEntry, UUID> {

	MailOutboxEntry save(MailOutboxEntry entry);

	void delete(MailOutboxEntry entry);

	long count();

	/**
	 * Los correos listos para salir, bloqueados y salteando los que otro ya tiene bloqueados
	 * ({@code FOR UPDATE SKIP LOCKED}: {@code jakarta.persistence.lock.timeout = -2}). PostgreSQL vuelve a evaluar
	 * la condición sobre la fila bloqueada: uno que otro reservó mientras se esperaba ya no cumple.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
	@Query("select m from MailOutboxEntry m where m.nextAttemptAt <= :now order by m.nextAttemptAt, m.id")
	List<MailOutboxEntry> lockDue(Instant now, Limit limit);

	/** Ese correo, si está listo para salir, bloqueado como {@link #lockDue}. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
	@Query("select m from MailOutboxEntry m where m.id = :id and m.nextAttemptAt <= :now")
	List<MailOutboxEntry> lockDueById(UUID id, Instant now);

	/** Ese correo, esperando a quien lo tenga bloqueado. La hora se toma después. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<MailOutboxEntry> findForUpdateById(UUID id);
}
