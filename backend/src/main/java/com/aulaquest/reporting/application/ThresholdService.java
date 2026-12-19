package com.aulaquest.reporting.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.reporting.domain.AlertThreshold;
import com.aulaquest.reporting.domain.alert.ThresholdSettings;
import com.aulaquest.reporting.domain.port.AlertBreaches;
import com.aulaquest.reporting.domain.port.AlertThresholds;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Los umbrales de alertas de la organización. Los maneja el administrador, para cualquier cohorte de
 * la organización o para todas. Apagar o borrar un umbral cierra sus alertas abiertas, como el
 * sistema viejo ({@code AlertThresholdServiceImpl.updateThreshold} y {@code deleteThreshold}).
 */
@Service
public class ThresholdService {

	/** El índice único de los umbrales vivos. */
	static final String LIVE_KEY = "reporting_alert_threshold_live_key";
	private static final Sort ORDER = Sort.by("createdAt", "id");

	private final AlertThresholds thresholds;
	private final AlertBreaches breaches;
	private final OpenAlerts openAlerts;
	private final CohortReportGuard cohorts;
	private final Clock clock;

	public ThresholdService(AlertThresholds thresholds, AlertBreaches breaches, OpenAlerts openAlerts,
			CohortReportGuard cohorts, Clock clock) {
		this.thresholds = thresholds;
		this.breaches = breaches;
		this.openAlerts = openAlerts;
		this.cohorts = cohorts;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public List<ThresholdView> list() {
		return thresholds.findByDeletedAtIsNull(ORDER).stream().map(ThresholdView::of).toList();
	}

	@Transactional(readOnly = true)
	public ThresholdView get(UUID id) {
		return ThresholdView.of(thresholds.findByIdAndDeletedAtIsNull(id).orElseThrow(ThresholdService::notFound));
	}

	@Transactional
	public ThresholdView create(ThresholdInput input) {
		ThresholdSettings settings = new ThresholdSettings(input.indicator(), input.minValue(), input.maxValue(),
				input.durationMinutes());
		if (input.cohortId() != null) {
			cohorts.find(input.cohortId());
		}
		if (thresholds.existsLive(input.indicator(), input.cohortId())) {
			throw duplicate();
		}
		AlertThreshold threshold = new AlertThreshold(settings, input.cohortId(),
				input.enabled() == null || input.enabled(), clock.instant());
		try {
			return ThresholdView.of(thresholds.saveAndFlush(threshold));
		} catch (DataIntegrityViolationException e) {
			if (UniqueKeys.violated(e, LIVE_KEY)) {
				throw duplicate();
			}
			throw e;
		}
	}

	/**
	 * Cambia el rango, la duración y si está prendido. Reinicia la cuenta de la duración. El mínimo y el
	 * máximo se reemplazan; la duración y {@code enabled} que no vienen quedan como estaban, como el
	 * sistema viejo ({@code AlertThresholdServiceImpl.java:145-153}).
	 */
	@Transactional
	public ThresholdView update(UUID id, ThresholdInput input) {
		AlertThreshold threshold = locked(id);
		threshold.target().requireUnchanged(input.indicator(), input.cohortId());
		Integer duration = input.durationMinutes() != null ? input.durationMinutes() : threshold.durationMinutes();
		ThresholdSettings settings = new ThresholdSettings(threshold.indicator(), input.minValue(), input.maxValue(),
				duration);
		boolean wasEnabled = threshold.enabled();
		Instant now = clock.instant();
		threshold.update(settings, input.enabled(), now);
		if (wasEnabled && !threshold.enabled()) {
			openAlerts.resolveAll(threshold, AlertTexts.THRESHOLD_DISABLED, now);
		}
		return ThresholdView.of(thresholds.saveAndFlush(threshold));
	}

	/** Lo borra (lógico) y cierra sus alertas abiertas; sus alertas cerradas quedan. */
	@Transactional
	public void delete(UUID id) {
		AlertThreshold threshold = locked(id);
		Instant now = clock.instant();
		openAlerts.resolveAll(threshold, AlertTexts.THRESHOLD_DELETED, now);
		breaches.deleteByThresholdId(threshold.id());
		threshold.delete(now);
		thresholds.saveAndFlush(threshold);
	}

	private AlertThreshold locked(UUID id) {
		return thresholds.findForUpdateById(id).filter(threshold -> !threshold.deleted())
				.orElseThrow(ThresholdService::notFound);
	}

	private static ProblemException notFound() {
		return new ProblemException(ProblemType.NOT_FOUND, "No existe ese umbral.");
	}

	private static ProblemException duplicate() {
		return new ProblemException(ProblemType.CONFLICT,
				"Ya hay un umbral de ese indicador para esa cohorte (o para todas): hay que cambiar ese.");
	}
}
