package com.aulaquest.reporting.application;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.reporting.domain.risk.RiskAssessment;
import com.aulaquest.reporting.domain.risk.RiskLevel;

/**
 * El panel de una cohorte.
 *
 * @param approvalRate aprobados sobre resueltos, en porcentaje; {@code null} si nadie resolvió nada
 */
public record CohortPanelView(UUID cohortId, String cohortName, List<Row> students,
		Map<RiskLevel, Integer> riskDistribution, BigDecimal approvalRate) {

	/** Un alumno con su actividad y su riesgo a la hora del pedido. */
	public record Row(StudentLine line, RiskAssessment risk) {
	}
}
