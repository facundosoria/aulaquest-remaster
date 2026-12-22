package com.aulaquest.roadmap.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.roadmap.domain.Roadmap;
import com.aulaquest.roadmap.domain.port.RowLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;

/**
 * Bloquea con la consulta del repositorio (que filtra por organización) y después relee la fila: si ya estaba cargada
 * en la transacción, Hibernate devuelve esa instancia con lo que tenía antes de esperar el bloqueo, y {@code refresh}
 * la pisa con lo que hay en la base. Como {@code community.CommunityRowLocking}.
 */
@Component
class RoadmapRowLocking implements RowLocks {

	private final RoadmapRoadmapRepository roadmaps;
	private final EntityManager entityManager;

	RoadmapRowLocking(RoadmapRoadmapRepository roadmaps, EntityManager entityManager) {
		this.roadmaps = roadmaps;
		this.entityManager = entityManager;
	}

	@Override
	public Optional<Roadmap> lockRoadmapOf(UUID cohortId) {
		return roadmaps.findForUpdateByCohortId(cohortId).map(this::reread);
	}

	private <T> T reread(T locked) {
		entityManager.refresh(locked);
		return locked;
	}
}
