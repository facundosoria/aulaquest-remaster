package com.aulaquest.chat.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.chat.domain.Report;
import com.aulaquest.chat.domain.ReportStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Los reportes de la organización del hilo. */
public interface Reports {

	/** Guarda ya: un segundo reporte pendiente del mismo miembro sobre el mismo mensaje choca contra el único. */
	Report saveAndFlush(Report report);

	Optional<Report> findById(UUID id);

	boolean existsByReporterIdAndMessageIdAndStatus(UUID reporterId, UUID messageId, ReportStatus status);

	/** Los reportes de la cohorte en ese estado; el orden lo pone {@code pageable} (por el índice de la cohorte). */
	Page<Report> findByCohortIdAndStatus(UUID cohortId, ReportStatus status, Pageable pageable);
}
