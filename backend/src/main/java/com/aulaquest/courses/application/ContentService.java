package com.aulaquest.courses.application;

import java.util.UUID;

import com.aulaquest.courses.domain.ContentKind;
import com.aulaquest.courses.domain.CourseContent;
import com.aulaquest.courses.domain.CourseSection;
import com.aulaquest.courses.domain.DeletedFile;
import com.aulaquest.courses.domain.port.Contents;
import com.aulaquest.courses.domain.port.DeletedFiles;
import com.aulaquest.courses.domain.port.Sections;
import com.aulaquest.courses.spi.CoursesProblem;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.files.FileType;
import com.aulaquest.platform.spi.files.StoredFile;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Los contenidos del material. Como con las secciones, toda escritura toma la cohorte hasta el final. */
@Service
public class ContentService {

	private final Contents contents;
	private final Sections sections;
	private final CohortGuard guard;
	private final CoursesTime time;
	private final DeletedFiles deletedFiles;

	public ContentService(Contents contents, Sections sections, CohortGuard guard, CoursesTime time,
			DeletedFiles deletedFiles) {
		this.deletedFiles = deletedFiles;
		this.contents = contents;
		this.sections = sections;
		this.guard = guard;
		this.time = time;
	}

	@Transactional
	public ContentView addLink(AuthenticatedUser user, UUID sectionId, String title, String description, String url) {
		CourseSection section = lockedToAdd(user, sectionId);
		return ContentView.of(contents.saveAndFlush(CourseContent.link(section, title, description, url,
				nextPosition(sectionId), user.accountId(), time.now())));
	}

	/**
	 * Lo que se puede saber antes de recibir un archivo, sin bloquear nada: rechaza temprano lo que igual se iba a
	 * rechazar. Lo que vale es lo que revisa {@link #addFile}.
	 *
	 * @param declaredBytes el largo que anuncia el pedido, o -1
	 */
	@Transactional(readOnly = true)
	public void checkFileFits(AuthenticatedUser user, UUID sectionId, long declaredBytes) {
		UUID cohortId = sections.findCohortIdOf(sectionId).orElseThrow(SectionService::noSuchSection);
		guard.checkWritableContents(cohortId, user);
		requireRoom(sectionId);
		requireQuota(cohortId, Math.max(declaredBytes, 1));
	}

	/** La fila de un archivo ya guardado, con el cupo vuelto a mirar con la cohorte tomada. */
	@Transactional
	public ContentView addFile(AuthenticatedUser user, UUID sectionId, String title, StoredFile stored,
			String fileName, FileType type) {
		CourseSection section = lockedToAdd(user, sectionId);
		requireQuota(section.cohortId(), stored.size());
		return ContentView.of(contents.saveAndFlush(CourseContent.file(section, title, null, stored, fileName, type,
				nextPosition(sectionId), user.accountId(), time.now())));
	}

	private CourseSection lockedToAdd(AuthenticatedUser user, UUID sectionId) {
		guard.requireWritableContents(
				sections.findCohortIdOf(sectionId).orElseThrow(SectionService::noSuchSection), user);
		// Después de tener la cohorte: si la borraron mientras se esperaba, ya no está.
		CourseSection section = sections.findById(sectionId).orElseThrow(SectionService::noSuchSection);
		requireRoom(sectionId);
		return section;
	}

	private void requireRoom(UUID sectionId) {
		if (contents.countBySectionId(sectionId) >= CourseContent.MAX_PER_SECTION) {
			throw new ProblemException(ProblemType.CONFLICT,
					"La sección ya tiene " + CourseContent.MAX_PER_SECTION + " contenidos.");
		}
	}

	private void requireQuota(UUID cohortId, long bytes) {
		if (contents.sumSizeBytes(cohortId) + bytes > CourseContent.MAX_COHORT_BYTES) {
			throw new ProblemException(CoursesProblem.STORAGE_QUOTA_EXCEEDED,
					"Los archivos de la cohorte no pueden pasar de "
							+ CourseContent.MAX_COHORT_BYTES / 1024 / 1024 + " MB.");
		}
	}

	private int nextPosition(UUID sectionId) {
		return contents.findLastPosition(sectionId).map(last -> last + 1).orElse(0);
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
		content.update(title, description, url, user.accountId(), time.now());
		return ContentView.of(contents.saveAndFlush(content));
	}

	@Transactional
	public void delete(AuthenticatedUser user, UUID contentId) {
		CourseContent content = lockedForWrite(user, contentId);
		if (content.kind() == ContentKind.FILE) {
			deletedFiles.save(DeletedFile.of(content, time.now()));
		}
		contents.delete(content);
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
