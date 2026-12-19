package com.aulaquest.reporting.api.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.reporting.application.CohortPanelView;
import com.aulaquest.reporting.domain.risk.RiskFactor;
import com.aulaquest.reporting.domain.risk.RiskLevel;

/**
 * El panel de una cohorte.
 *
 * @param riskDistribution alumnos por nivel; están los tres
 * @param approvalRate aprobados sobre resueltos, en porcentaje con dos decimales; {@code null} sin resueltos
 */
public record CohortPanelResponse(UUID cohortId, String cohortName, List<StudentRow> students,
		Map<RiskLevel, Integer> riskDistribution, BigDecimal approvalRate) {

	/** Un alumno; {@code lastActivityAt} es {@code null} si nunca hizo nada. */
	public record StudentRow(UUID accountId, String firstNames, String lastNames, String studentNumber,
			Instant enrolledAt, Instant lastActivityAt, int attempts, int challengesPassed, int challengesFailed,
			int livesExhausted, RiskLevel riskLevel, List<RiskFactor> riskFactors) {
	}

	public static CohortPanelResponse of(CohortPanelView panel) {
		return new CohortPanelResponse(panel.cohortId(), panel.cohortName(),
				panel.students().stream().map(CohortPanelResponse::row).toList(), panel.riskDistribution(),
				panel.approvalRate());
	}

	private static StudentRow row(CohortPanelView.Row row) {
		var student = row.line().student();
		var progress = row.line().progress();
		return new StudentRow(student.accountId(), student.firstNames(), student.lastNames(), student.studentNumber(),
				student.enrolledAt(), progress.lastActivityAt(), progress.attempts(), progress.challengesPassed(),
				progress.challengesFailed(), progress.livesExhausted(), row.risk().level(), row.risk().factors());
	}
}
