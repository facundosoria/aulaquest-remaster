package com.aulaquest.roadmap.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.roadmap.domain.Section;
import org.springframework.data.jpa.repository.Query;

/** Las secciones de la organización del hilo. */
public interface Sections {

	Section saveAndFlush(Section section);

	Optional<Section> findById(UUID id);

	/** Las secciones de un camino, en una consulta: en su orden, y el id desempata. */
	List<Section> findByRoadmapIdOrderByPositionAscIdAsc(UUID roadmapId);

	void delete(Section section);

	/**
	 * La cohorte de la sección, <b>sin cargarla</b>: quien escribe la pide para saber qué camino bloquear, y una
	 * sección cargada antes del bloqueo quedaría en la transacción con lo que tenía antes de esperar.
	 */
	@Query("select r.cohortId from RoadmapSection s, RoadmapRoadmap r where s.id = :id and r.id = s.roadmapId")
	Optional<UUID> findCohortIdById(UUID id);
}
