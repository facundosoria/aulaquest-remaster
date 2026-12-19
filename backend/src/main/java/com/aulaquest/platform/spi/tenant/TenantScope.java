package com.aulaquest.platform.spi.tenant;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * La organización para la que trabaja el hilo actual. Toda consulta sobre una tabla con dueño
 * (una entity con {@code @TenantId}) queda filtrada por ella sin que el código lo pida: si no hay
 * organización, no se ve ninguna fila.
 *
 * <p>En un pedido HTTP la fija la cadena de seguridad con la organización del usuario. Fuera de
 * eso (login, jobs, datos de arranque) se fija a mano con {@link #call}.
 */
public final class TenantScope {

	private static final ThreadLocal<UUID> CURRENT = new ThreadLocal<>();

	private TenantScope() {
	}

	public static Optional<UUID> current() {
		return Optional.ofNullable(CURRENT.get());
	}

	/** Ejecuta {@code work} dentro de la organización dada y después restaura la anterior. */
	public static <T> T call(UUID organizationId, Supplier<T> work) {
		UUID previous = CURRENT.get();
		if (organizationId.equals(previous)) {
			return work.get();
		}
		// La organización se lee al abrir la transacción: cambiarla después no tendría efecto y las
		// consultas seguirían viendo la anterior.
		if (TransactionSynchronizationManager.isActualTransactionActive()) {
			throw new IllegalStateException("No se puede cambiar de organización dentro de una transacción abierta.");
		}
		CURRENT.set(organizationId);
		try {
			return work.get();
		} finally {
			if (previous == null) {
				CURRENT.remove();
			} else {
				CURRENT.set(previous);
			}
		}
	}

	public static void run(UUID organizationId, Runnable work) {
		call(organizationId, () -> {
			work.run();
			return null;
		});
	}
}
