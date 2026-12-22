package com.aulaquest.grading;

import java.util.UUID;

import com.aulaquest.grading.spi.GradingProfile;
import com.aulaquest.grading.spi.GradingQueue;
import com.aulaquest.grading.spi.GradingRequest;
import com.aulaquest.grading.spi.GradingTicket;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Encolar como lo haría otro módulo: con la organización en el hilo y dentro de una transacción (la sonda de los
 * tests de {@code grading}).
 *
 * <p>La cola es de toda la instalación y no tiene organización: los tests que cuentan la cola entera o que piden
 * trabajo la vacían antes ({@link #vaciar}), porque lo que dejan los demás tests se repartiría primero.
 */
public final class Cola {

	public static final String PLAN = "{\"suites\":[{\"id\":\"basicos\",\"points\":10}]}";

	private final GradingQueue queue;
	private final TransactionTemplate transaction;

	public Cola(GradingQueue queue, TransactionTemplate transaction) {
		this.queue = queue;
		this.transaction = transaction;
	}

	public static GradingRequest pedido(String clave, UUID alumno) {
		return pedido(clave, alumno, GradingProfile.JAVA21_JUNIT);
	}

	public static GradingRequest pedido(String clave, UUID alumno, GradingProfile perfil) {
		return new GradingRequest(FuentesDePrueba.REQUESTER, clave, alumno, perfil, null, null, "codigo-" + clave,
				"pruebas-" + clave, PLAN);
	}

	/** Encola en una transacción propia que se confirma. */
	public GradingTicket encolar(UUID organizacion, GradingRequest pedido) {
		return TenantScope.call(organizacion, () -> transaction.execute(tx -> queue.submit(pedido)));
	}

	/** Encola y deshace la transacción de quien encoló. */
	public GradingTicket encolarYDeshacer(UUID organizacion, GradingRequest pedido) {
		return TenantScope.call(organizacion, () -> transaction.execute(tx -> {
			GradingTicket ticket = queue.submit(pedido);
			tx.setRollbackOnly();
			return ticket;
		}));
	}

	/**
	 * Cierra todo lo que está en la cola, de cualquier organización, como si hubiera fallado por infraestructura. Es
	 * la única limpieza de datos de estos tests: la cola es una sola para toda la instalación.
	 */
	public static void vaciar(JdbcTemplate jdbc) {
		jdbc.update("UPDATE grading_job SET status = 'INFRA_FAILED', started_at = coalesce(started_at, now()),"
				+ " finished_at = now() WHERE status IN ('QUEUED', 'RUNNING')");
		jdbc.update("UPDATE grading_queue_entry SET status = 'CLOSED', lease_hash = NULL, lease_expires_at = NULL,"
				+ " closed_at = now() WHERE status IN ('QUEUED', 'RUNNING')");
	}
}
