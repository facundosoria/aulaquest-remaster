package com.aulaquest.courses.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.courses.domain.CourseSection;
import org.springframework.data.jpa.repository.Query;

/** Las secciones de la organización del hilo. Para escribir una, antes se bloquea su cohorte. */
public interface Sections {

	CourseSection saveAndFlush(CourseSection section);

	void delete(CourseSection section);

	Optional<CourseSection> findById(UUID id);

	/** La cohorte de la sección sin cargarla: así se la lee después de bloquear la cohorte. */
	@Query("select s.cohortId from CourseSection s where s.id = :id")
	Optional<UUID> findCohortIdOf(UUID id);

	List<CourseSection> findByCohortIdOrderByPositionAscIdAsc(UUID cohortId);

	List<CourseSection> findByCohortIdAndVisibleTrueOrderByPositionAscIdAsc(UUID cohortId);

	long countByCohortId(UUID cohortId);

	/** Vacío si la cohorte no tiene ninguna. */
	@Query("select max(s.position) from CourseSection s where s.cohortId = :cohortId")
	Optional<Integer> findLastPosition(UUID cohortId);
}
