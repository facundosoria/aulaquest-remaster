package com.aulaquest.reporting.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.reporting.domain.StudentActivity;
import com.aulaquest.reporting.domain.port.StudentActivities;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Carga la actividad de los alumnos. En la ola B lo llaman los oyentes de los eventos de
 * {@code challenges} (intentos y desafíos resueltos) y de {@code economy} (vidas agotadas), dentro de
 * la organización del evento ({@code TenantScope}); hasta entonces lo llaman los tests.
 *
 * <p>Crea la fila del alumno si no existe y suma; la última actividad nunca retrocede. Cada llamada
 * es su propia transacción y bloquea la fila: dos eventos del mismo alumno a la vez no se pisan. Si
 * dos crean la fila a la vez, el que pierde contra el índice único vuelve a intentar una vez y la
 * encuentra.
 *
 * <p>Su transacción es siempre nueva ({@code PROPAGATION_REQUIRES_NEW}), aunque quien llama tenga
 * una abierta: un oyente posterior al commit todavía tiene la transacción del evento atada al hilo, y
 * unirse a ella no guardaría nada; y un choque contra el índice único dentro de una transacción ajena
 * la dejaría abortada, sin reintento posible ({@code PLAN.md} §11 n.º 82).
 *
 * <p>No revisa que la cohorte ni el alumno existan: lo que llega es un hecho de otro módulo.
 */
@Service
public class ActivityRecorder {

	private final StudentActivities activities;
	private final TransactionTemplate transaction;
	private final Clock clock;

	public ActivityRecorder(StudentActivities activities, PlatformTransactionManager transactions, Clock clock) {
		this.activities = activities;
		this.transaction = new TransactionTemplate(transactions);
		this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		this.clock = clock;
	}

	/** Entregó un intento de un desafío. */
	public void attempted(UUID cohortId, UUID accountId, Instant at) {
		record(cohortId, accountId, at, activity -> activity.attempted(at, clock.instant()));
	}

	/** Resolvió un desafío: lo aprobó, o lo falló y no le quedan intentos. */
	public void settled(UUID cohortId, UUID accountId, boolean passed, Instant at) {
		record(cohortId, accountId, at, activity -> activity.settled(passed, at, clock.instant()));
	}

	/** Agotó las vidas. */
	public void livesExhausted(UUID cohortId, UUID accountId, Instant at) {
		record(cohortId, accountId, at, activity -> activity.livesExhausted(at, clock.instant()));
	}

	private void record(UUID cohortId, UUID accountId, Instant at, Consumer<StudentActivity> change) {
		Objects.requireNonNull(cohortId, "Falta la cohorte");
		Objects.requireNonNull(accountId, "Falta el alumno");
		Objects.requireNonNull(at, "Falta cuándo pasó");
		if (TenantScope.current().isEmpty()) {
			throw new IllegalStateException("Sin organización en el hilo no se carga actividad");
		}
		try {
			apply(cohortId, accountId, at, change);
		} catch (DataIntegrityViolationException createdByAnother) {
			apply(cohortId, accountId, at, change);
		}
	}

	private void apply(UUID cohortId, UUID accountId, Instant at, Consumer<StudentActivity> change) {
		transaction.executeWithoutResult(status -> {
			StudentActivity activity = activities.findForUpdateByCohortIdAndAccountId(cohortId, accountId)
					.orElseGet(() -> new StudentActivity(cohortId, accountId, at, clock.instant()));
			change.accept(activity);
			activities.saveAndFlush(activity);
		});
	}
}
