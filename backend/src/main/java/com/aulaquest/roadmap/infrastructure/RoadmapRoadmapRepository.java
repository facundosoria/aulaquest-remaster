package com.aulaquest.roadmap.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.roadmap.domain.Roadmap;
import com.aulaquest.roadmap.domain.port.Roadmaps;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface RoadmapRoadmapRepository extends Repository<Roadmap, UUID>, Roadmaps {

	/** Solo para {@link RoadmapRowLocking}, que relee la fila: si ya estaba cargada, esto no la relee. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Roadmap> findForUpdateByCohortId(UUID cohortId);
}
