package com.aulaquest.chat.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.chat.domain.Report;
import com.aulaquest.chat.domain.port.Reports;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface ChatReportRepository extends Repository<Report, UUID>, Reports {

	/** Solo para {@link ChatRowLocking}, que relee la fila: si ya estaba cargada, esto no la relee. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Report> findForUpdateById(UUID id);
}
