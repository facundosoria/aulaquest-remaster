package com.aulaquest.roadmap.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.roadmap.domain.Node;
import org.springframework.data.jpa.repository.Query;

/** Los nodos de la organización del hilo. */
public interface Nodes {

	/** Guarda ya: un desafío que ya está en otro nodo choca acá contra el único parcial, y no al confirmar. */
	Node saveAndFlush(Node node);

	Optional<Node> findById(UUID id);

	/** Los nodos de un camino, en una consulta: en su orden, y el id desempata. */
	List<Node> findByRoadmapIdOrderByPositionAscIdAsc(UUID roadmapId);

	/** El nodo de un desafío: un desafío está en un solo nodo del camino de su cohorte. */
	Optional<Node> findByChallengeId(UUID challengeId);

	void delete(Node node);

	/** La cohorte del nodo, <b>sin cargarlo</b>, como {@link Sections#findCohortIdById}. */
	@Query("select r.cohortId from RoadmapNode n, RoadmapRoadmap r where n.id = :id and r.id = n.roadmapId")
	Optional<UUID> findCohortIdById(UUID id);
}
