package com.aulaquest.notifications.infrastructure;

import java.util.UUID;

import com.aulaquest.platform.spi.tenant.TenantScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;

/**
 * Cómo corre un oyente de {@code notifications}: en la organización del evento y <b>sin lanzar nunca</b>. Un aviso
 * que falla no puede convertir en error un pedido que ya quedó guardado ({@code AGENTS.md}, "Cómo se trabaja"
 * n.º 10): se deja una línea en el log con lo que identifica al evento y la clase del error (sin su mensaje ni su
 * traza, que pueden traer texto de un usuario) y se sigue. No hay reintento: un aviso
 * perdido no se reconstruye ({@code docs/specs/notifications/plan.md}, "Eventos que escucha").
 */
final class EventScope {

	private static final Logger log = LoggerFactory.getLogger(EventScope.class);

	private EventScope() {
	}

	/**
	 * @param what el tipo de evento y sus ids, sin textos ni direcciones: es lo único del evento que va al log
	 * @param work lo que hace el oyente, ya dentro de la organización
	 */
	static void run(UUID organizationId, String what, Runnable work) {
		try {
			TenantScope.run(organizationId, work);
		} catch (RuntimeException e) {
			// Solo la clase del error: su mensaje y su traza pueden traer texto de un usuario (un título, un motivo).
			log.error("notifications no pudo avisar por {} (organización {}): {}; el aviso se pierde sin reintento",
					what, organizationId, NestedExceptionUtils.getMostSpecificCause(e).getClass().getName());
		}
	}
}
