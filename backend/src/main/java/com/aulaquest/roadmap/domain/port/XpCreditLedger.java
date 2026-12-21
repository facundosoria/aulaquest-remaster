package com.aulaquest.roadmap.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.roadmap.domain.XpCredit;
import com.aulaquest.roadmap.spi.XpSource;
import org.springframework.data.jpa.repository.Query;

/** La XP acreditada por otros módulos, de la organización del hilo. Solo se agrega. */
public interface XpCreditLedger {

	/** Guarda ya: una referencia repetida choca acá contra el único, y no al confirmar. */
	XpCredit saveAndFlush(XpCredit credit);

	Optional<XpCredit> findBySourceAndReferenceId(XpSource source, UUID referenceId);

	/** La suma de lo acreditado a un alumno en una cohorte; 0 sin créditos. */
	@Query("select coalesce(sum(c.xp), 0) from RoadmapXpCredit c where c.cohortId = :cohortId and c.studentId = :studentId")
	long sumXp(UUID cohortId, UUID studentId);
}
