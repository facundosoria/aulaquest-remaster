package com.aulaquest.reporting.domain.alert;

import java.util.Objects;
import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.reporting.domain.risk.Indicator;

/**
 * Qué mide un umbral y dónde: el indicador y la cohorte ({@code null}: todas las activas). No se
 * cambian; para otro indicador u otra cohorte se crea otro umbral, como en el sistema viejo
 * ({@code AlertThresholdValidator.validateUpdate}).
 */
public record ThresholdTarget(Indicator indicator, UUID cohortId) {

	public ThresholdTarget {
		Objects.requireNonNull(indicator);
	}

	/**
	 * Un pedido de cambio puede repetir el indicador y la cohorte, o no mandarlos.
	 *
	 * @throws ProblemException 400 si pide otro indicador u otra cohorte
	 */
	public void requireUnchanged(Indicator requestedIndicator, UUID requestedCohortId) {
		if (requestedIndicator != null && requestedIndicator != indicator) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"El indicador de un umbral no se cambia: hay que crear otro.");
		}
		if (requestedCohortId != null && !requestedCohortId.equals(cohortId)) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"La cohorte de un umbral no se cambia: hay que crear otro.");
		}
	}
}
