package com.aulaquest.reporting.domain.port;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.reporting.domain.Alert;
import com.aulaquest.reporting.domain.alert.AlertStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;

/** Las alertas de la organización del hilo. */
public interface Alerts {

	Alert saveAndFlush(Alert alert);

	Optional<Alert> findById(UUID id);

	/** Solo el umbral de la alerta, sin cargarla: para bloquear el umbral antes de leerla. */
	@Query("select a.thresholdId from Alert a where a.id = :id")
	Optional<UUID> findThresholdIdById(UUID id);

	/** La abierta de un umbral en una cohorte: hay como mucho una. */
	Optional<Alert> findByThresholdIdAndCohortIdAndStatus(UUID thresholdId, UUID cohortId, AlertStatus status);

	List<Alert> findByThresholdIdAndStatus(UUID thresholdId, AlertStatus status);

	/** Todas, con los filtros que vengan ({@code null} es sin filtro). */
	@Query("""
			select a from Alert a
			where (:status is null or a.status = :status)
			  and (:cohortId is null or a.cohortId = :cohortId)
			""")
	Page<Alert> findFiltered(AlertStatus status, UUID cohortId, Pageable pageable);

	/** Las de esas cohortes, con el filtro de estado que venga. */
	@Query("""
			select a from Alert a
			where a.cohortId in :cohortIds and (:status is null or a.status = :status)
			""")
	Page<Alert> findInCohorts(Collection<UUID> cohortIds, AlertStatus status, Pageable pageable);
}
