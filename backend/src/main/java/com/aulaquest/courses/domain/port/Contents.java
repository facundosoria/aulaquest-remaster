package com.aulaquest.courses.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.courses.domain.CourseContent;
import org.springframework.data.jpa.repository.Query;

/** Los contenidos de la organización del hilo. Para escribir uno, antes se bloquea su cohorte. */
public interface Contents {

	CourseContent saveAndFlush(CourseContent content);

	void delete(CourseContent content);

	Optional<CourseContent> findById(UUID id);

	/** La cohorte del contenido sin cargarlo: así se lo lee después de bloquear la cohorte. */
	@Query("select c.cohortId from CourseContent c where c.id = :id")
	Optional<UUID> findCohortIdOf(UUID id);

	List<CourseContent> findByCohortIdOrderByPositionAscIdAsc(UUID cohortId);

	List<CourseContent> findBySectionIdOrderByPositionAscIdAsc(UUID sectionId);

	long countBySectionId(UUID sectionId);

	/** Vacío si la sección no tiene ninguno. */
	@Query("select max(c.position) from CourseContent c where c.sectionId = :sectionId")
	Optional<Integer> findLastPosition(UUID sectionId);

	/** Lo que ocupan los archivos de la cohorte; lo borrado ya no cuenta. */
	@Query("select coalesce(sum(c.sizeBytes), 0) from CourseContent c where c.cohortId = :cohortId")
	long sumSizeBytes(UUID cohortId);

	@Query("select c.fileId from CourseContent c where c.fileId is not null")
	List<UUID> findFileIds();

	void deleteBySectionId(UUID sectionId);
}
