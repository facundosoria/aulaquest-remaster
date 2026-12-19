package com.aulaquest.reporting.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.courses.spi.CohortSummary;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.reporting.domain.risk.CohortIndicators;
import com.aulaquest.reporting.domain.risk.RiskClassifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * El panel del docente: cada alumno de la cohorte con su actividad y su riesgo, cuántos hay en cada
 * nivel y la tasa de aprobación. El riesgo se calcula al leer, con la hora del pedido.
 */
@Service
public class CohortPanelService {

	private final CohortReportGuard guard;
	private final CohortStudents students;
	private final Clock clock;

	public CohortPanelService(CohortReportGuard guard, CohortStudents students, Clock clock) {
		this.guard = guard;
		this.students = students;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public CohortPanelView panel(AuthenticatedUser user, UUID cohortId) {
		CohortSummary cohort = guard.require(cohortId, user);
		Instant now = clock.instant();
		List<CohortPanelView.Row> rows = students.of(cohortId).stream()
				.map(line -> new CohortPanelView.Row(line, RiskClassifier.classify(line.progress(), now))).toList();
		return new CohortPanelView(cohort.id(), cohort.name(), rows,
				CohortIndicators.distribution(rows.stream().map(CohortPanelView.Row::risk).toList()),
				CohortIndicators.approvalRate(rows.stream().map(row -> row.line().progress()).toList()).orElse(null));
	}
}
