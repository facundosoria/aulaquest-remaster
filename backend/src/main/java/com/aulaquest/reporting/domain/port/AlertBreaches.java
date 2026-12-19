package com.aulaquest.reporting.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.reporting.domain.AlertBreach;

/** Las ventanas de duración de la organización del hilo. Se escriben con la fila del umbral bloqueada. */
public interface AlertBreaches {

	AlertBreach saveAndFlush(AlertBreach breach);

	Optional<AlertBreach> findByThresholdIdAndCohortId(UUID thresholdId, UUID cohortId);

	void delete(AlertBreach breach);

	/** Las de un umbral, de todas sus cohortes. */
	void deleteByThresholdId(UUID thresholdId);
}
