package com.aulaquest.reporting.infrastructure;

import java.util.UUID;

import com.aulaquest.challenges.spi.ClosedBy;
import com.aulaquest.challenges.spi.event.AttemptCorrected;
import com.aulaquest.challenges.spi.event.AttemptGraded;
import com.aulaquest.challenges.spi.event.ChallengeResultChanged;
import com.aulaquest.economy.spi.event.LivesExhausted;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.reporting.application.ActivityRecorder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Escucha a {@code challenges} y a {@code economy} después del commit, en la organización del evento. Nunca
 * lanza ({@code AGENTS.md}, "Cómo se trabaja" n.º 10): el intento ya quedó guardado. Sin reintento; qué se
 * pierde está en {@code docs/specs/reporting/spec.md}, "Si un oyente falla".
 */
@Component
class ActivityEvents {

	private static final Logger log = LoggerFactory.getLogger(ActivityEvents.class);

	private final ActivityRecorder recorder;

	ActivityEvents(ActivityRecorder recorder) {
		this.recorder = recorder;
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(AttemptGraded event) {
		safely(event.organizationId(), "AttemptGraded attempt=" + event.attemptId(), () -> {
			// El vencimiento no es algo que haya hecho el alumno: cuenta, pero no es actividad.
			if (event.closedBy() == ClosedBy.EXPIRY) {
				recorder.expired(event.cohortId(), event.studentId(), event.attemptId(), event.occurredAt());
			} else {
				// La hora de la entrega: con corrección manual, occurredAt puede ser días después.
				recorder.attempted(event.cohortId(), event.studentId(), event.attemptId(), event.studentActedAt());
			}
		});
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(ChallengeResultChanged event) {
		safely(event.organizationId(),
				"ChallengeResultChanged challenge=" + event.challengeId() + " student=" + event.studentId(), () -> {
					// Sin estado anterior es la apertura del primer intento; los demás salen de corregir uno.
					if (event.previousStatus() == null) {
						recorder.challengeOpened(event.cohortId(), event.studentId(), event.occurredAt());
					} else {
						recorder.resultsChanged(event.cohortId(), event.studentId(), event.occurredAt());
					}
				});
	}

	/**
	 * Se corrigió o se anuló un intento: se vuelven a preguntar intentos, aprobados y fallados, así que repetirlo da
	 * lo mismo. Anular un desaprobado baja los intentos sin cambiar ningún resultado. No es actividad del alumno.
	 */
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(AttemptCorrected event) {
		safely(event.organizationId(), "AttemptCorrected attempt=" + event.attemptId(),
				() -> recorder.resultsChanged(event.cohortId(), event.studentId(), event.occurredAt()));
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on(LivesExhausted event) {
		safely(event.organizationId(), "LivesExhausted entry=" + event.entryId(), () -> recorder
				.livesExhausted(event.cohortId(), event.studentId(), event.entryId(), event.occurredAt()));
	}

	/** Al log van los ids y la clase del error, sin la nota del alumno ni el mensaje. */
	private static void safely(UUID organizationId, String what, Runnable work) {
		try {
			TenantScope.run(organizationId, work);
		} catch (RuntimeException e) {
			log.error("reporting no pudo guardar la actividad de {} (organización {}): {}; sigue sin reintento", what,
					organizationId, NestedExceptionUtils.getMostSpecificCause(e).getClass().getName());
		}
	}
}
