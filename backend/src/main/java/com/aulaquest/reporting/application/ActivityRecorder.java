package com.aulaquest.reporting.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

import com.aulaquest.challenges.spi.ChallengeResultStatus;
import com.aulaquest.challenges.spi.ChallengeResults;
import com.aulaquest.challenges.spi.StudentChallengeResult;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.reporting.domain.CountedFact;
import com.aulaquest.reporting.domain.StudentActivity;
import com.aulaquest.reporting.domain.port.CountedFacts;
import com.aulaquest.reporting.domain.port.StudentActivities;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Carga la actividad de los alumnos. Lo llaman los oyentes de los eventos de {@code challenges}
 * (intentos y desafíos resueltos) y de {@code economy} (vidas agotadas), dentro de la organización del
 * evento ({@code TenantScope}).
 *
 * <p>Los intentos y los desafíos aprobados y fallados no se suman: se preguntan a {@code challenges} con la
 * fila bloqueada, así que un aviso perdido se corrige con el siguiente. Las vidas agotadas sí se suman, una
 * sola vez por su asiento. El aviso de un intento corregido y el de unas vidas dejan constancia
 * ({@link CountedFact}) en la misma transacción: repetido no cambia nada. Las llamadas sin referencia suman
 * siempre; las usan los tests que arman un panel.
 *
 * <p>Crea la fila del alumno si no existe y la cambia; la última actividad nunca retrocede. Cada llamada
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
	private final CountedFacts facts;
	private final ChallengeResults results;
	private final TransactionTemplate transaction;
	private final Clock clock;

	public ActivityRecorder(StudentActivities activities, CountedFacts facts, ChallengeResults results,
			PlatformTransactionManager transactions, Clock clock) {
		this.activities = activities;
		this.facts = facts;
		this.results = results;
		this.transaction = new TransactionTemplate(transactions);
		this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		this.clock = clock;
	}

	/** Entregó un intento de un desafío. */
	public void attempted(UUID cohortId, UUID accountId, Instant at) {
		record(cohortId, accountId, at, activity -> activity.attempted(at, clock.instant()));
	}

	/**
	 * Un intento que entregó el alumno, corregido: es actividad, y los intentos, aprobados y fallados pasan a ser los que
	 * dice {@code challenges} ahora.
	 *
	 * @throws ProblemException 409 si el aviso de ese intento ya llegó para otro alumno u otra cohorte
	 */
	public void attempted(UUID cohortId, UUID accountId, UUID attemptId, Instant at) {
		recordOnce(CountedFact.Kind.ATTEMPT_GRADED, attemptId, cohortId, accountId, at,
				activity -> {
					copyFromChallenges(activity);
					activity.active(at, clock.instant());
				});
	}

	/**
	 * Un intento que cerró el vencimiento: está en el total igual, pero no mueve la última actividad. Si el
	 * alumno todavía no tiene fila, la que nace toma {@code at}: la columna no admite vacío.
	 */
	public void expired(UUID cohortId, UUID accountId, UUID attemptId, Instant at) {
		recordOnce(CountedFact.Kind.ATTEMPT_GRADED, attemptId, cohortId, accountId, at,
				this::copyFromChallenges);
	}

	/** Abrió el primer intento de un desafío: es actividad, y de paso se vuelven a preguntar intentos y resultados. */
	public void challengeOpened(UUID cohortId, UUID accountId, Instant at) {
		record(cohortId, accountId, at, activity -> {
			copyFromChallenges(activity);
			activity.active(at, clock.instant());
		});
	}

	/**
	 * Cambió el resultado de algún desafío: los intentos, aprobados y fallados pasan a ser los que dice {@code challenges}
	 * ahora. Repetirlo da lo mismo, y recupera lo que un aviso anterior no haya guardado. No mueve la última
	 * actividad: el aviso no dice quién cerró el intento.
	 */
	public void resultsChanged(UUID cohortId, UUID accountId, Instant at) {
		record(cohortId, accountId, at, this::copyFromChallenges);
	}

	/** Resolvió un desafío: lo aprobó, o lo falló y no le quedan intentos. */
	public void settled(UUID cohortId, UUID accountId, boolean passed, Instant at) {
		record(cohortId, accountId, at, activity -> activity.settled(passed, at, clock.instant()));
	}

	/** Agotó las vidas. */
	public void livesExhausted(UUID cohortId, UUID accountId, Instant at) {
		record(cohortId, accountId, at, activity -> activity.livesExhausted(at, clock.instant()));
	}

	/**
	 * El asiento que dejó al alumno sin vidas, contado una sola vez. No mueve la última actividad: sale de corregir
	 * un intento, que ya la mueve si lo entregó el alumno.
	 *
	 * @throws ProblemException 409 si ese asiento ya se contó para otro alumno u otra cohorte
	 */
	public void livesExhausted(UUID cohortId, UUID accountId, UUID entryId, Instant at) {
		recordOnce(CountedFact.Kind.LIVES_EXHAUSTED, entryId, cohortId, accountId, at,
				activity -> activity.countLivesExhausted(clock.instant()));
	}

	private void copyFromChallenges(StudentActivity activity) {
		copyAttempts(activity);
		copyResults(activity);
	}

	private void copyAttempts(StudentActivity activity) {
		activity.attempts(results.gradedAttempts(activity.cohortId(), activity.accountId()), clock.instant());
	}

	private void copyResults(StudentActivity activity) {
		var now = results.ofStudent(activity.cohortId(), activity.accountId()).stream()
				.map(StudentChallengeResult::status).toList();
		activity.results((int) now.stream().filter(status -> status == ChallengeResultStatus.PASSED).count(),
				(int) now.stream().filter(status -> status == ChallengeResultStatus.FAILED).count(), clock.instant());
	}

	private void record(UUID cohortId, UUID accountId, Instant at, Consumer<StudentActivity> change) {
		record(cohortId, accountId, at, null, change);
	}

	private void recordOnce(CountedFact.Kind kind, UUID referenceId, UUID cohortId, UUID accountId, Instant at,
			Consumer<StudentActivity> change) {
		Objects.requireNonNull(referenceId, "Falta la referencia");
		record(cohortId, accountId, at, new Reference(kind, referenceId), change);
	}

	private void record(UUID cohortId, UUID accountId, Instant at, Reference once, Consumer<StudentActivity> change) {
		Objects.requireNonNull(cohortId, "Falta la cohorte");
		Objects.requireNonNull(accountId, "Falta el alumno");
		Objects.requireNonNull(at, "Falta cuándo pasó");
		if (TenantScope.current().isEmpty()) {
			throw new IllegalStateException("Sin organización en el hilo no se carga actividad");
		}
		try {
			apply(cohortId, accountId, at, once, change);
		} catch (DataIntegrityViolationException createdByAnother) {
			apply(cohortId, accountId, at, once, change);
		}
	}

	private void apply(UUID cohortId, UUID accountId, Instant at, Reference once, Consumer<StudentActivity> change) {
		transaction.executeWithoutResult(status -> {
			var locked = activities.findForUpdateByCohortIdAndAccountId(cohortId, accountId);
			// Se mira después del bloqueo: dos entregas del mismo evento hacen fila y la segunda la ve.
			if (once != null && alreadyCounted(once, cohortId, accountId)) {
				return;
			}
			StudentActivity activity = locked
					.orElseGet(() -> new StudentActivity(cohortId, accountId, at, clock.instant()));
			change.accept(activity);
			activities.saveAndFlush(activity);
			if (once != null) {
				facts.saveAndFlush(new CountedFact(once.kind(), once.id(), cohortId, accountId, clock.instant()));
			}
		});
	}

	private boolean alreadyCounted(Reference once, UUID cohortId, UUID accountId) {
		var counted = facts.findByKindAndReferenceId(once.kind(), once.id());
		if (counted.isPresent() && !counted.get().isFor(cohortId, accountId)) {
			throw new ProblemException(ProblemType.CONFLICT, "Ese hecho ya se contó para otro alumno o cohorte.");
		}
		return counted.isPresent();
	}

	private record Reference(CountedFact.Kind kind, UUID id) {
	}
}
