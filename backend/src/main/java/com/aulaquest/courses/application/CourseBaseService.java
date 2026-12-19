package com.aulaquest.courses.application;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.courses.domain.CourseBase;
import com.aulaquest.courses.domain.port.CourseBases;
import com.aulaquest.courses.domain.port.Cohorts;
import com.aulaquest.courses.domain.rules.NameKeys;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.page.Pages;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Las materias de la organización del hilo. */
@Service
public class CourseBaseService {

	/** Para preguntar "otra con ese nombre" cuando la materia todavía no tiene id. */
	private static final UUID NO_ID = new UUID(0L, 0L);
	private static final Sort BY_NAME = Sort.by("name", "id");
	/** Los índices únicos de la migración {@code courses_nucleo}. */
	private static final String NAME_KEY_INDEX = "courses_course_base_name_key";
	private static final String SHORT_NAME_KEY_INDEX = "courses_course_base_short_name_key";

	private final CourseBases courseBases;
	private final Cohorts cohorts;
	private final CoursesTime time;

	public CourseBaseService(CourseBases courseBases, Cohorts cohorts, CoursesTime time) {
		this.courseBases = courseBases;
		this.cohorts = cohorts;
		this.time = time;
	}

	@Transactional(readOnly = true)
	public Page<CourseBaseView> list(Optional<Boolean> active, int page, int size) {
		Pageable pageable = Pages.request(page, size, BY_NAME);
		Page<CourseBase> bases = active.map(wanted -> courseBases.findByActive(wanted, pageable))
				.orElseGet(() -> courseBases.findAll(pageable));
		return bases.map(CourseBaseView::of);
	}

	@Transactional(readOnly = true)
	public CourseBaseView get(UUID id) {
		return CourseBaseView.of(find(id));
	}

	@Transactional
	public CourseBaseView create(CourseBaseInput input, UUID by) {
		CourseBase base = new CourseBase(input.name(), input.shortName(), input.shortDescription(),
				input.longDescription(), by, time.now());
		requireNamesFree(input.name(), input.shortName(), NO_ID);
		return CourseBaseView.of(save(base));
	}

	@Transactional
	public CourseBaseView update(UUID id, CourseBaseInput input, UUID by) {
		CourseBase base = find(id);
		// Antes de cambiar la entity: con ella sucia, la consulta la guardaría primero y chocaría ahí.
		if (base.isActive()) {
			requireNamesFree(input.name(), input.shortName(), id);
		}
		base.update(input.name(), input.shortName(), input.shortDescription(), input.longDescription(), by, time.now());
		return CourseBaseView.of(save(base));
	}

	/** Al volver, su nombre no puede chocar con una materia activa que se creó mientras estaba desactivada. */
	@Transactional
	public CourseBaseView activate(UUID id, UUID by) {
		CourseBase base = find(id);
		requireNamesFree(base.name(), base.shortName(), id);
		base.activate(by, time.now());
		return CourseBaseView.of(save(base));
	}

	/**
	 * Con alguna cohorte sin dar de baja (borrador, activa o archivada) no se desactiva, como el sistema
	 * viejo ({@code CourseBaseService.delete}): si no, un borrador se podría activar sobre una materia
	 * desactivada.
	 */
	@Transactional
	public CourseBaseView deactivate(UUID id, UUID by) {
		CourseBase base = find(id);
		if (cohorts.existsByCourseBase_IdAndActiveTrue(id)) {
			throw new ProblemException(ProblemType.CONFLICT,
					"La materia tiene cohortes: no se puede desactivar. Antes hay que dar de baja cada una.");
		}
		base.deactivate(by, time.now());
		return CourseBaseView.of(save(base));
	}

	private CourseBase find(UUID id) {
		return courseBases.findById(id)
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No existe esa materia."));
	}

	/** Un nombre que no tiene clave no se revisa acá: la entity lo rechaza con 400. */
	private void requireNamesFree(String name, String shortName, UUID self) {
		String nameKey = NameKeys.of(name);
		if (nameKey != null && courseBases.existsByNameKeyAndActiveTrueAndIdNot(nameKey, self)) {
			throw nameTaken("name", "Ya hay una materia activa con ese nombre.");
		}
		String shortNameKey = NameKeys.of(shortName);
		if (shortNameKey != null && courseBases.existsByShortNameKeyAndActiveTrueAndIdNot(shortNameKey, self)) {
			throw nameTaken("shortName", "Ya hay una materia activa con ese nombre corto.");
		}
	}

	/**
	 * Dos con el mismo nombre a la vez: la segunda choca contra el índice único. Solo ese choque es
	 * "nombre en uso"; cualquier otra violación sigue hasta el manejador de errores.
	 */
	private CourseBase save(CourseBase base) {
		try {
			return courseBases.saveAndFlush(base);
		} catch (DataIntegrityViolationException e) {
			if (UniqueKeys.violated(e, NAME_KEY_INDEX)) {
				throw nameTaken("name", "Ya hay una materia activa con ese nombre.");
			}
			if (UniqueKeys.violated(e, SHORT_NAME_KEY_INDEX)) {
				throw nameTaken("shortName", "Ya hay una materia activa con ese nombre corto.");
			}
			throw e;
		}
	}

	private static ProblemException nameTaken(String field, String detail) {
		return new ProblemException(ProblemType.NAME_TAKEN, detail, Map.of("field", field));
	}
}
