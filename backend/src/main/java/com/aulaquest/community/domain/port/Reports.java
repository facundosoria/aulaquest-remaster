package com.aulaquest.community.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.community.domain.Report;
import com.aulaquest.community.domain.ReportStatus;
import com.aulaquest.community.domain.TargetType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Los reportes de la organización del hilo. */
public interface Reports {

	/** Guarda ya: un reporte pendiente repetido choca contra el único parcial en este momento. */
	Report saveAndFlush(Report report);

	Optional<Report> findById(UUID id);

	/** Si ese miembro ya tiene un reporte con ese estado sobre eso: la respuesta clara; la garantía es el único parcial. */
	boolean existsByReporterIdAndTargetTypeAndTargetIdAndStatus(UUID reporterId, TargetType targetType, UUID targetId,
			ReportStatus status);

	/** Los reportes de una cohorte con ese estado: lo orden lo da {@code pageable}. */
	Page<Report> findByCohortIdAndStatus(UUID cohortId, ReportStatus status, Pageable pageable);
}
