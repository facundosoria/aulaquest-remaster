package com.aulaquest.grading.domain.port;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.grading.domain.GradingJob;
import com.aulaquest.grading.domain.QueueEntry;
import com.aulaquest.grading.spi.GradingProfile;

/**
 * Las filas bloqueadas ({@code SELECT … FOR UPDATE}) hasta el final de la transacción y <b>leídas de la base
 * después de tener el bloqueo</b>: una consulta con bloqueo de JPA devuelve la instancia que ya estaba cargada en la
 * transacción, con lo que tenía antes de esperar ({@code PLAN.md} §11 n.º 121).
 *
 * <p>Orden de los bloqueos en todo {@code grading}, siempre el mismo: el candado de la cola, la entrada y el
 * trabajo. Encolar y repartir toman el candado; mandar el resultado, cerrar por un archivo demasiado grande y vencer
 * un lease toman solo la entrada y el trabajo. La hora se toma después del último bloqueo.
 */
public interface RowLocks {

	/** El candado de la cola: hasta el final de la transacción nadie más encola ni reparte. */
	void lockQueue();

	/** La entrada del trabajo, de cualquier organización. */
	Optional<QueueEntry> lockEntry(UUID jobId);

	/** La entrada en cola más vieja de esos perfiles; se pide con el candado de la cola ya tomado. */
	Optional<QueueEntry> lockOldestQueued(Collection<GradingProfile> profiles);

	/** El trabajo de la organización del hilo. */
	Optional<GradingJob> lockJob(UUID jobId);
}
