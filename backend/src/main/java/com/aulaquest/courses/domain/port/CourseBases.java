package com.aulaquest.courses.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.courses.domain.CourseBase;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Las materias de la organización del hilo. */
public interface CourseBases {

	CourseBase save(CourseBase courseBase);

	/** Guarda ya, para que dos con el mismo nombre a la vez choquen acá contra el índice único. */
	CourseBase saveAndFlush(CourseBase courseBase);

	Optional<CourseBase> findById(UUID id);

	Optional<CourseBase> findByIdAndActiveTrue(UUID id);

	Page<CourseBase> findAll(Pageable pageable);

	Page<CourseBase> findByActive(boolean active, Pageable pageable);

	/** Otra materia activa (no la {@code exceptId}) con ese nombre. */
	boolean existsByNameKeyAndActiveTrueAndIdNot(String nameKey, UUID exceptId);

	boolean existsByShortNameKeyAndActiveTrueAndIdNot(String shortNameKey, UUID exceptId);
}
