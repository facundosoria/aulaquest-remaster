package com.aulaquest.notifications.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.notifications.domain.Notification;

/**
 * Las filas bloqueadas ({@code SELECT … FOR UPDATE}) hasta el final de la transacción y <b>leídas de la base
 * después de tener el bloqueo</b>: una consulta con bloqueo de JPA devuelve la instancia que ya estaba cargada en
 * la transacción, con lo que tenía antes de esperar. Marcar leído decide con lo que ve acá y toma la hora después.
 */
public interface RowLocks {

	/** El aviso, solo si es de esa cuenta (en la organización del hilo); de otra cuenta es como si no existiera. */
	Optional<Notification> lockOwn(UUID notificationId, UUID recipientId);

	/** Hasta {@code limit} avisos sin leer de la cuenta, en el orden de su id. */
	List<Notification> lockUnreadOf(UUID recipientId, int limit);
}
