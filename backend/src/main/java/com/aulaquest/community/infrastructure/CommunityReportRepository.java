package com.aulaquest.community.infrastructure;

import java.util.List;
import java.util.UUID;

import com.aulaquest.community.domain.Report;
import com.aulaquest.community.domain.TargetType;
import com.aulaquest.community.domain.port.Reports;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface CommunityReportRepository extends Repository<Report, UUID>, Reports {

	/**
	 * Solo para {@link CommunityRowLocking}, que relee las filas: los reportes pendientes sobre eso, bloqueados en el
	 * orden de su id.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			SELECT r FROM CommunityReport r
			WHERE r.targetType = :targetType AND r.targetId = :targetId AND r.status = com.aulaquest.community.domain.ReportStatus.PENDING
			ORDER BY r.id""")
	List<Report> findPendingForUpdate(@Param("targetType") TargetType targetType, @Param("targetId") UUID targetId);
}
