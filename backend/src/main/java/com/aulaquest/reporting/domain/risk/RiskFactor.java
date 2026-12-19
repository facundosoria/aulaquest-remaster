package com.aulaquest.reporting.domain.risk;

/** Por qué un alumno quedó en su nivel. Los nombres son los del sistema viejo: el front ya los conoce. */
public enum RiskFactor {
	/** Más de 10 días sin actividad: rojo. */
	INACTIVITY_GT_10_DAYS,
	/** De 5 a 10 días sin actividad: amarillo. */
	INACTIVITY_5_TO_10_DAYS,
	/** Con muestra suficiente, más de 60% de desafíos fallados: rojo. */
	FAILURE_RATE_GT_60,
	/** Con muestra suficiente, de 40% a 60% de fallados: amarillo. */
	FAILURE_RATE_40_TO_60,
	/** Con muestra suficiente, 70% o más de aprobados: verde. */
	APPROVAL_RATE_GE_70,
	/** Menos de 3 desafíos resueltos: las tasas no se miran. */
	INSUFFICIENT_SAMPLE,
	/** Agotó las vidas alguna vez: rojo, solo si el factor está prendido. */
	LIVES_EXHAUSTED,
	/** Con muestra suficiente, menos de 70% de aprobados sin llegar a 40% de fallados: amarillo. */
	MODERATE_PERFORMANCE_GAP
}
