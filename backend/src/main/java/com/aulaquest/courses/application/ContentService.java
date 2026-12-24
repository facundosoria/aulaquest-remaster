package com.aulaquest.courses.application;

import java.util.UUID;

import com.aulaquest.courses.domain.CourseContent;
import com.aulaquest.courses.domain.CourseSection;
import com.aulaquest.courses.domain.port.Contents;
import com.aulaquest.courses.domain.port.Sections;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Los enlaces del material. Como con las secciones, toda escritura toma la cohorte hasta el final. */
@Service
public class ContentService {

	private final Contents contents;
	private final Sections sections;
	private final CohortGuard guard;
	private final CoursesTime time;

	public ContentService(Contents contents, Sections sections, CohortGuard guard, CoursesTime time) {
		this.contents = contents;
		this.sections = sections;
		this.guard = guard;
		this.time = time;
	}

	@Transactional
	public ContentView addLink(AuthenticatedUser user, UUID sectionId, String title, String description, String url) {
		guard.requireWritableContents(
				sections.findCohortIdOf(sectionId).orElseThrow(SectionService::noSuchSection), user);
		// Después de tener la cohorte: si la borraron mientras se esperaba, ya no está.
		CourseSection section = sections.findById(sectionId).orElseThrow(SectionService::noSuchSection);
		if (contents.countBySectionId(sectionId) >= CourseContent.MAX_PER_SECTION) {
			throw new ProblemException(ProblemType.CONFLICT,
					"La sección ya tiene " + CourseContent.MAX_PER_SECTION + " contenidos.");
		}
		int position = contents.findLastPosition(sectionId).map(last -> last + 1).orElse(0);
		return ContentView.of(contents.saveAndFlush(
				CourseContent.link(section, title, description, url, position, user.accountId(), time.now())));
	}

	/** @param version la que leyó quien edita: si el contenido cambió desde entonces, 409 */
	@Transactional
	public ContentView update(AuthenticatedUser user, UUID contentId, String title, String description, String url,
			Integer version) {
		if (version == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Falta \"version\".");
		}
		CourseContent content = lockedForWrite(user, contentId);
		if (content.version() != version) {
			throw new ProblemException(ProblemType.CONFLICT,
					"Otra persona cambió el contenido. Volvé a cargarlo antes de guardar.");
		}
		content.updateLink(title, description, url, user.accountId(), time.now());
		return ContentView.of(contents.saveAndFlush(content));
	}

	@Transactional
	public void delete(AuthenticatedUser user, UUID contentId) {
		contents.delete(lockedForWrite(user, contentId));
	}

	private CourseContent lockedForWrite(AuthenticatedUser user, UUID contentId) {
		guard.requireWritableContents(
				contents.findCohortIdOf(contentId).orElseThrow(ContentService::noSuchContent), user);
		return contents.findById(contentId).orElseThrow(ContentService::noSuchContent);
	}

	private static ProblemException noSuchContent() {
		return new ProblemException(ProblemType.NOT_FOUND, "No existe ese contenido.");
	}
}
