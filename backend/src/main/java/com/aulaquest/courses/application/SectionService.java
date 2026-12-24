package com.aulaquest.courses.application;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.aulaquest.courses.domain.CohortAccess;
import com.aulaquest.courses.domain.ContentKind;
import com.aulaquest.courses.domain.CourseContent;
import com.aulaquest.courses.domain.CourseSection;
import com.aulaquest.courses.domain.DeletedFile;
import com.aulaquest.courses.domain.port.Contents;
import com.aulaquest.courses.domain.port.DeletedFiles;
import com.aulaquest.courses.domain.port.Sections;
import com.aulaquest.courses.domain.rules.ContentOrder;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Las secciones del material. Toda escritura toma la cohorte hasta el final: el tope, el lugar en la lista y la
 * versión se deciden de a uno, y archivar espera o se ve.
 */
@Service
public class SectionService {

	private final Sections sections;
	private final Contents contents;
	private final CohortGuard guard;
	private final CoursesTime time;
	private final DeletedFiles deletedFiles;

	public SectionService(Sections sections, Contents contents, CohortGuard guard, CoursesTime time,
			DeletedFiles deletedFiles) {
		this.deletedFiles = deletedFiles;
		this.contents = contents;
		this.sections = sections;
		this.guard = guard;
		this.time = time;
	}

	@Transactional(readOnly = true)
	public List<SectionView> list(AuthenticatedUser user, UUID cohortId) {
		CohortAccess access = guard.require(cohortId, user, CohortAccess::canReadContents).access();
		List<CourseSection> found = access.seesHiddenContents()
				? sections.findByCohortIdOrderByPositionAscIdAsc(cohortId)
				: sections.findByCohortIdAndVisibleTrueOrderByPositionAscIdAsc(cohortId);
		Map<UUID, List<ContentView>> inside = contents.findByCohortIdOrderByPositionAscIdAsc(cohortId).stream()
				.collect(Collectors.groupingBy(CourseContent::sectionId,
						Collectors.mapping(ContentView::of, Collectors.toList())));
		return found.stream().map(s -> SectionView.of(s, inside.getOrDefault(s.id(), List.of()))).toList();
	}

	/** Una oculta, para el alumno, no existe. */
	@Transactional(readOnly = true)
	public SectionView get(AuthenticatedUser user, UUID sectionId) {
		CourseSection section = sections.findById(sectionId).orElseThrow(SectionService::noSuchSection);
		CohortAccess access = guard.require(section.cohortId(), user, CohortAccess::canReadContents).access();
		if (!section.isVisible() && !access.seesHiddenContents()) {
			throw noSuchSection();
		}
		return view(section);
	}

	@Transactional
	public SectionView create(AuthenticatedUser user, UUID cohortId, String title, String description) {
		guard.requireWritableContents(cohortId, user);
		if (sections.countByCohortId(cohortId) >= CourseSection.MAX_PER_COHORT) {
			throw new ProblemException(ProblemType.CONFLICT,
					"La cohorte ya tiene " + CourseSection.MAX_PER_COHORT + " secciones.");
		}
		int position = sections.findLastPosition(cohortId).map(last -> last + 1).orElse(0);
		return SectionView.of(sections.saveAndFlush(
				new CourseSection(cohortId, title, description, position, user.accountId(), time.now())), List.of());
	}

	/** @param version la que leyó quien edita: si la sección cambió desde entonces, 409 */
	@Transactional
	public SectionView update(AuthenticatedUser user, UUID sectionId, String title, String description,
			Boolean visible, Integer version) {
		if (visible == null || version == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Faltan \"visible\" o \"version\".");
		}
		CourseSection section = lockedForWrite(user, sectionId);
		if (section.version() != version) {
			throw new ProblemException(ProblemType.CONFLICT,
					"Otra persona cambió la sección. Volvé a cargarla antes de guardar.");
		}
		section.update(title, description, visible, user.accountId(), time.now());
		return view(sections.saveAndFlush(section));
	}

	@Transactional
	public void delete(AuthenticatedUser user, UUID sectionId) {
		CourseSection section = lockedForWrite(user, sectionId);
		for (CourseContent content : contents.findBySectionIdOrderByPositionAscIdAsc(sectionId)) {
			if (content.kind() == ContentKind.FILE) {
				deletedFiles.save(DeletedFile.of(content, time.now()));
			}
		}
		contents.deleteBySectionId(sectionId);
		sections.delete(section);
	}

	private SectionView view(CourseSection section) {
		return SectionView.of(section,
				contents.findBySectionIdOrderByPositionAscIdAsc(section.id()).stream().map(ContentView::of).toList());
	}

	/** @param ids todas las secciones de la cohorte, en el orden nuevo */
	@Transactional
	public List<SectionView> reorder(AuthenticatedUser user, UUID cohortId, List<UUID> ids) {
		guard.requireWritableContents(cohortId, user);
		Map<UUID, CourseSection> current = sections.findByCohortIdOrderByPositionAscIdAsc(cohortId).stream()
				.collect(Collectors.toMap(CourseSection::id, Function.identity()));
		ContentOrder.check(ids, List.copyOf(current.keySet()));
		for (int position = 0; position < ids.size(); position++) {
			CourseSection section = current.get(ids.get(position));
			section.moveTo(position, user.accountId(), time.now());
			sections.saveAndFlush(section);
		}
		return list(user, cohortId);
	}

	/** @param ids todos los contenidos de la sección, en el orden nuevo */
	@Transactional
	public SectionView reorderContents(AuthenticatedUser user, UUID sectionId, List<UUID> ids) {
		CourseSection section = lockedForWrite(user, sectionId);
		Map<UUID, CourseContent> current = contents.findBySectionIdOrderByPositionAscIdAsc(sectionId).stream()
				.collect(Collectors.toMap(CourseContent::id, Function.identity()));
		ContentOrder.check(ids, List.copyOf(current.keySet()));
		for (int position = 0; position < ids.size(); position++) {
			CourseContent content = current.get(ids.get(position));
			content.moveTo(position, user.accountId(), time.now());
			contents.saveAndFlush(content);
		}
		return view(section);
	}

	/** La sección leída después de tener la cohorte: lo que confirmó quien la tenía ya se ve. */
	private CourseSection lockedForWrite(AuthenticatedUser user, UUID sectionId) {
		guard.requireWritableContents(
				sections.findCohortIdOf(sectionId).orElseThrow(SectionService::noSuchSection), user);
		return sections.findById(sectionId).orElseThrow(SectionService::noSuchSection);
	}

	static ProblemException noSuchSection() {
		return new ProblemException(ProblemType.NOT_FOUND, "No existe esa sección.");
	}
}
