package com.aulaquest.economy.infrastructure;

import com.aulaquest.courses.spi.event.CohortArchived;
import com.aulaquest.courses.spi.event.StudentEnrolled;
import com.aulaquest.courses.spi.event.StudentUnenrolled;
import com.aulaquest.economy.application.AccountLifecycle;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Escucha a {@code courses} después del commit, en la organización del evento. Sin reintento: si un
 * oyente falla, la inscripción ya quedó guardada y quien la aprobó recibe su respuesta igual; la cuenta
 * se abre la primera vez que se use ({@code AccountOpener}). Un retiro o un archivo perdido deja la
 * cuenta abierta ({@code docs/specs/economy/plan.md}, "Riesgos").
 */
@Component
class CoursesEvents {

	private final AccountLifecycle lifecycle;

	CoursesEvents(AccountLifecycle lifecycle) {
		this.lifecycle = lifecycle;
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(StudentEnrolled event) {
		TenantScope.run(event.organizationId(),
				() -> lifecycle.enrolled(event.cohortId(), event.accountId(), event.enrollmentId()));
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(StudentUnenrolled event) {
		TenantScope.run(event.organizationId(), () -> lifecycle.unenrolled(event.cohortId(), event.accountId()));
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(CohortArchived event) {
		TenantScope.run(event.organizationId(), () -> lifecycle.archived(event.cohortId()));
	}
}
