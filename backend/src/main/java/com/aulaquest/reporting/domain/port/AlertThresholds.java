package com.aulaquest.reporting.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.reporting.domain.AlertThreshold;
import com.aulaquest.reporting.domain.risk.Indicator;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

/** Los umbrales de la organización del hilo. Uno borrado solo lo ven las alertas que dejó. */
public interface AlertThresholds {

	/** Guarda ya, para que dos umbrales iguales a la vez choquen acá contra el índice único. */
	AlertThreshold saveAndFlush(AlertThreshold threshold);

	Optional<AlertThreshold> findByIdAndDeletedAtIsNull(UUID id);

	/**
	 * El umbral con su fila bloqueada hasta el final de la transacción. Todo lo que escribe sus alertas
	 * o su ventana pasa antes por acá: evaluar, cerrar a mano, cambiarlo y borrarlo.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<AlertThreshold> findForUpdateById(UUID id);

	List<AlertThreshold> findByDeletedAtIsNull(Sort sort);

	/** Los que se evalúan: prendidos y sin borrar. */
	List<AlertThreshold> findByEnabledTrueAndDeletedAtIsNull(Sort sort);

	/** Si ya hay uno vivo de ese indicador para esa cohorte ({@code null}: para todas). */
	@Query("""
			select case when count(t) > 0 then true else false end from AlertThreshold t
			where t.indicator = :indicator and t.deletedAt is null
			  and (t.cohortId = :cohortId or (t.cohortId is null and :cohortId is null))
			""")
	boolean existsLive(Indicator indicator, UUID cohortId);
}
