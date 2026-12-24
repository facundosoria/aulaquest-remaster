package com.aulaquest.economy.infrastructure;

import com.aulaquest.courses.spi.event.CohortArchived;
import com.aulaquest.courses.spi.event.StudentEnrolled;
import com.aulaquest.courses.spi.event.StudentUnenrolled;
import com.aulaquest.economy.application.AccountLifecycle;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Escucha a {@code courses} después del commit, en la organización del evento. Nunca lanza
 * ({@code AGENTS.md}, "Cómo se trabaja" n.º 10): si algo falla, lo registra con lo que identifica al
 * evento y sigue; la inscripción ya quedó guardada y quien la aprobó recibe su respuesta igual. Sin
 * reintento: una cuenta que no se abrió (o no se reabrió) se asegura la primera vez que se usa
 * ({@code AccountOpener}); un retiro o un archivo perdido deja la cuenta abierta hasta el repaso diario
 * ({@code AccountSweepJob}; {@code PLAN.md} §11 n.º 120 y 500).
 */
@Component
class CoursesEvents {

	private static final Logger log = LoggerFactory.getLogger(CoursesEvents.class);

	private final AccountLifecycle lifecycle;

	CoursesEvents(AccountLifecycle lifecycle) {
		this.lifecycle = lifecycle;
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(StudentEnrolled event) {
		safely(event, () -> TenantScope.run(event.organizationId(),
				() -> lifecycle.enrolled(event.cohortId(), event.accountId(), event.enrollmentId())));
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(StudentUnenrolled event) {
		safely(event, () -> TenantScope.run(event.organizationId(),
				() -> lifecycle.closeIfNotStudying(event.cohortId(), event.accountId())));
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(CohortArchived event) {
		safely(event, () -> TenantScope.run(event.organizationId(), () -> lifecycle.archived(event.cohortId())));
	}

	/** El evento entero va al registro: sus ids (organización, cohorte, cuenta, inscripción) lo identifican. */
	private static void safely(Object event, Runnable work) {
		try {
			work.run();
		} catch (RuntimeException e) {
			log.error("economy no pudo procesar {}; sigue sin reintento", event, e);
		}
	}
}
