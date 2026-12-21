package com.aulaquest.chat.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.chat.domain.Report;
import com.aulaquest.chat.domain.ReportStatus;

/** Los reportes de la organización del hilo. */
public interface Reports {

	/** Guarda ya: un segundo reporte pendiente del mismo miembro sobre el mismo mensaje choca contra el único. */
	Report saveAndFlush(Report report);

	Optional<Report> findById(UUID id);

	boolean existsByReporterIdAndMessageIdAndStatus(UUID reporterId, UUID messageId, ReportStatus status);
}
