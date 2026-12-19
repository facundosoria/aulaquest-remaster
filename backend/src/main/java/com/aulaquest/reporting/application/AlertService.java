package com.aulaquest.reporting.application;

import java.time.Clock;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.page.Pages;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.reporting.domain.Alert;
import com.aulaquest.reporting.domain.CohortReportAccess;
import com.aulaquest.reporting.domain.alert.AlertStatus;
import com.aulaquest.reporting.domain.port.AlertBreaches;
import com.aulaquest.reporting.domain.port.AlertThresholds;
import com.aulaquest.reporting.domain.port.Alerts;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ver y cerrar alertas. Quién ve las de qué cohorte lo decide {@link CohortReportAccess}, con
 * {@code cohortId} y sin él: el administrador, todas las de la organización; el docente, las de las
 * cohortes donde tiene un papel. Cerrar a mano es del administrador.
 */
@Service
public class AlertService {

	private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("triggeredAt"), Sort.Order.desc("id"));

	private final Alerts alerts;
	private final AlertThresholds thresholds;
	private final AlertBreaches breaches;
	private final CohortReportGuard cohorts;
	private final CohortMemberships memberships;
	private final Clock clock;

	public AlertService(Alerts alerts, AlertThresholds thresholds, AlertBreaches breaches, CohortReportGuard cohorts,
			CohortMemberships memberships, Clock clock) {
		this.alerts = alerts;
		this.thresholds = thresholds;
		this.breaches = breaches;
		this.cohorts = cohorts;
		this.memberships = memberships;
		this.clock = clock;
	}

	/**
	 * La más nueva primero.
	 *
	 * @param status {@code null}: abiertas y cerradas
	 * @param cohortId {@code null}: todas las que puede ver; si viene, tiene que poder ver esa cohorte
	 */
	@Transactional(readOnly = true)
	public Page<AlertView> list(AuthenticatedUser user, AlertStatus status, UUID cohortId, int page, int size) {
		Pageable pageable = Pages.request(page, size, NEWEST_FIRST);
		if (cohortId != null) {
			cohorts.require(cohortId, user);
			return alerts.findFiltered(status, cohortId, pageable).map(AlertView::of);
		}
		if (CohortReportAccess.seesAll(user.permissions())) {
			return alerts.findFiltered(status, null, pageable).map(AlertView::of);
		}
		// Las cohortes donde tiene un papel, filtradas con la misma regla que pide una sola cohorte.
		Set<UUID> own = memberships.cohortsWhereStaff(user.accountId()).stream()
				.filter(cohort -> CohortReportAccess.canSee(user.permissions(), user.role(),
						memberships.staffRole(cohort, user.accountId())))
				.collect(Collectors.toSet());
		if (own.isEmpty()) {
			return Page.empty(pageable);
		}
		return alerts.findInCohorts(own, status, pageable).map(AlertView::of);
	}

	/**
	 * La cierra a mano, con la hora. Si ya estaba cerrada, queda como estaba. Borra la cuenta de la
	 * duración: si el indicador sigue fuera de rango, la próxima evaluación vuelve a contar y abre otra
	 * (como {@code AlertEvaluationEngine.resolveManually} del sistema viejo).
	 */
	@Transactional
	public AlertView resolve(UUID id) {
		UUID thresholdId = alerts.findThresholdIdById(id).orElseThrow(AlertService::notFound);
		// Primero el umbral: así no se cruza con una evaluación que esté escribiendo esta alerta.
		thresholds.findForUpdateById(thresholdId);
		Alert alert = alerts.findById(id).orElseThrow(AlertService::notFound);
		if (alert.open()) {
			alert.resolve(alert.currentValue(), AlertTexts.RESOLVED_BY_HAND, clock.instant());
			alerts.saveAndFlush(alert);
			breaches.findByThresholdIdAndCohortId(thresholdId, alert.cohortId()).ifPresent(breaches::delete);
		}
		return AlertView.of(alert);
	}

	private static ProblemException notFound() {
		return new ProblemException(ProblemType.NOT_FOUND, "No existe esa alerta.");
	}
}
