package com.aulaquest.reporting.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.courses.spi.CohortDirectory;
import com.aulaquest.courses.spi.CohortSummary;
import com.aulaquest.identity.spi.OrganizationDirectory;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.reporting.domain.Alert;
import com.aulaquest.reporting.domain.AlertBreach;
import com.aulaquest.reporting.domain.AlertThreshold;
import com.aulaquest.reporting.domain.alert.AlertStatus;
import com.aulaquest.reporting.domain.alert.ThresholdEvaluation;
import com.aulaquest.reporting.domain.alert.ThresholdEvaluation.Outcome;
import com.aulaquest.reporting.domain.port.AlertBreaches;
import com.aulaquest.reporting.domain.port.AlertThresholds;
import com.aulaquest.reporting.domain.port.Alerts;
import com.aulaquest.reporting.domain.risk.CohortIndicators;
import com.aulaquest.reporting.domain.risk.StudentProgress;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Mide los indicadores de cada umbral prendido y abre, actualiza o cierra sus alertas
 * ({@link ThresholdEvaluation}). Un umbral de una cohorte mira esa cohorte mientras exista; uno de
 * todas mira cada cohorte activa de la organización, por separado. Una cohorte sin alumnos no se
 * evalúa.
 *
 * <p>Como el sistema viejo ({@code AlertSystemEvaluatorImpl}), cada par umbral y cohorte va en su
 * propia transacción, y uno que falla no frena a los demás. Esa transacción bloquea antes la fila del
 * umbral: la evaluación programada, la pedida a mano y un cierre a mano no se pisan. Si igual choca
 * contra un índice único, reintenta una vez.
 *
 * <p>La hora y el valor se toman con la fila ya bloqueada: si una evaluación esperó a otra, aplica
 * lo que ve después de ella y no lo que había medido antes de esperar.
 */
@Service
public class AlertEvaluator {

	private static final Logger log = LoggerFactory.getLogger(AlertEvaluator.class);
	private static final Sort ORDER = Sort.by("createdAt", "id");

	private final AlertThresholds thresholds;
	private final Alerts alerts;
	private final AlertBreaches breaches;
	private final CohortDirectory directory;
	private final CohortStudents students;
	private final OrganizationDirectory organizations;
	private final TransactionTemplate transaction;
	private final Clock clock;

	public AlertEvaluator(AlertThresholds thresholds, Alerts alerts, AlertBreaches breaches,
			CohortDirectory directory, CohortStudents students, OrganizationDirectory organizations,
			PlatformTransactionManager transactions, Clock clock) {
		this.thresholds = thresholds;
		this.alerts = alerts;
		this.breaches = breaches;
		this.directory = directory;
		this.students = students;
		this.organizations = organizations;
		this.transaction = new TransactionTemplate(transactions);
		this.clock = clock;
	}

	/**
	 * Todas las organizaciones activas, cada una dentro de la suya. Es lo que corre cada 15 minutos.
	 *
	 * @return cuántas alertas se abrieron, actualizaron o cerraron
	 */
	public int evaluateAll() {
		int changed = 0;
		for (UUID organization : organizations.activeIds()) {
			try {
				changed += TenantScope.call(organization, this::evaluateOrganization).size();
			} catch (RuntimeException e) {
				log.error("No se pudo evaluar las alertas de la organización {}", organization, e);
			}
		}
		return changed;
	}

	/**
	 * La organización del hilo. No se llama dentro de una transacción: cada par abre la suya.
	 *
	 * @return las alertas que se abrieron, actualizaron o cerraron
	 */
	public List<AlertView> evaluateOrganization() {
		if (TenantScope.current().isEmpty()) {
			throw new IllegalStateException("Sin organización en el hilo no se evalúan alertas");
		}
		if (TransactionSynchronizationManager.isActualTransactionActive()) {
			throw new IllegalStateException("La evaluación abre una transacción por umbral y cohorte");
		}
		List<AlertThreshold> enabled = thresholds.findByEnabledTrueAndDeletedAtIsNull(ORDER);
		if (enabled.isEmpty()) {
			return List.of();
		}
		List<UUID> active = null;
		List<AlertView> changed = new ArrayList<>();
		for (AlertThreshold threshold : enabled) {
			List<UUID> targets;
			if (threshold.cohortId() != null) {
				targets = directory.find(threshold.cohortId()).map(CohortSummary::id).stream().toList();
			} else {
				if (active == null) {
					active = directory.active().stream().map(CohortSummary::id).toList();
				}
				targets = active;
			}
			for (UUID cohortId : targets) {
				evaluate(threshold.id(), cohortId).ifPresent(changed::add);
			}
		}
		return changed;
	}

	private Optional<AlertView> evaluate(UUID thresholdId, UUID cohortId) {
		for (int attempt = 1; ; attempt++) {
			try {
				return transaction.execute(status -> apply(thresholdId, cohortId));
			} catch (DataIntegrityViolationException | PessimisticLockingFailureException e) {
				if (attempt == 2) {
					log.error("No se pudo evaluar el umbral {} en la cohorte {}", thresholdId, cohortId, e);
					return Optional.empty();
				}
			} catch (RuntimeException e) {
				log.error("No se pudo evaluar el umbral {} en la cohorte {}", thresholdId, cohortId, e);
				return Optional.empty();
			}
		}
	}

	/** Con la fila del umbral bloqueada: recién ahí mira si sigue prendido, la hora y el valor. */
	private Optional<AlertView> apply(UUID thresholdId, UUID cohortId) {
		Optional<AlertThreshold> locked = thresholds.findForUpdateById(thresholdId).filter(AlertThreshold::evaluable);
		if (locked.isEmpty()) {
			return Optional.empty();
		}
		AlertThreshold threshold = locked.get();
		Instant now = clock.instant();
		List<StudentProgress> cohort = students.of(cohortId).stream().map(StudentLine::progress).toList();
		Optional<BigDecimal> measured = CohortIndicators.measure(threshold.indicator(), cohort, now);
		if (measured.isEmpty()) {
			return Optional.empty();
		}
		BigDecimal value = measured.get();
		Optional<Alert> open = alerts.findByThresholdIdAndCohortIdAndStatus(thresholdId, cohortId, AlertStatus.ACTIVE);
		Optional<AlertBreach> breach = breaches.findByThresholdIdAndCohortId(thresholdId, cohortId);
		Outcome outcome = ThresholdEvaluation.evaluate(threshold.settings(), threshold.updatedAt(), value,
				open.isPresent(), breach.map(AlertBreach::window), now);

		switch (outcome.window()) {
			case START -> breaches.saveAndFlush(breach.map(existing -> {
				existing.restart(threshold, now);
				return existing;
			}).orElseGet(() -> new AlertBreach(threshold, cohortId, now)));
			case CLEAR -> breach.ifPresent(breaches::delete);
			case KEEP -> { }
		}
		return switch (outcome.alert()) {
			case OPEN -> Optional.of(AlertView.of(alerts.saveAndFlush(
					new Alert(threshold, cohortId, value, AlertTexts.outOfRange(threshold.settings(), value), now))));
			case UPDATE -> {
				Alert alert = open.orElseThrow();
				alert.measured(value, AlertTexts.outOfRange(threshold.settings(), value));
				yield Optional.of(AlertView.of(alerts.saveAndFlush(alert)));
			}
			case CLOSE -> {
				Alert alert = open.orElseThrow();
				alert.resolve(value, AlertTexts.backInRange(threshold.settings(), value), now);
				yield Optional.of(AlertView.of(alerts.saveAndFlush(alert)));
			}
			case WAIT, NONE -> Optional.empty();
		};
	}
}
