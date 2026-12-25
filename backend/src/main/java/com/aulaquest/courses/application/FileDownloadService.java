package com.aulaquest.courses.application;

import java.util.UUID;

import com.aulaquest.courses.domain.CohortAccess;
import com.aulaquest.courses.domain.ContentKind;
import com.aulaquest.courses.domain.CourseContent;
import com.aulaquest.courses.domain.CourseSection;
import com.aulaquest.courses.domain.port.Contents;
import com.aulaquest.courses.domain.port.Sections;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Quién puede bajar un archivo y cuánto ocupan. La transacción termina acá, antes del primer byte: no queda una conexión tomada
 * mientras alguien baja lento.
 */
@Service
public class FileDownloadService {

	private final Contents contents;
	private final Sections sections;
	private final CohortGuard guard;

	public FileDownloadService(Contents contents, Sections sections, CohortGuard guard) {
		this.contents = contents;
		this.sections = sections;
		this.guard = guard;
	}

	public record Download(UUID fileId, String fileName, String mediaType, long size) {
	}

	/** Lo mismo que ver la sección: el de una oculta, para el alumno, no existe. */
	@Transactional(readOnly = true)
	public Download find(AuthenticatedUser user, UUID contentId) {
		CourseContent content = contents.findById(contentId).orElseThrow(FileDownloadService::noSuchFile);
		CohortAccess access = guard.require(content.cohortId(), user, CohortAccess::canReadContents).access();
		CourseSection section = sections.findById(content.sectionId()).orElseThrow(FileDownloadService::noSuchFile);
		if (content.kind() != ContentKind.FILE || !section.isVisible() && !access.seesHiddenContents()) {
			throw noSuchFile();
		}
		return new Download(content.fileId(), content.fileName(), content.mediaType(), content.sizeBytes());
	}

	@Transactional(readOnly = true)
	public StorageView storage(AuthenticatedUser user, UUID cohortId) {
		guard.require(cohortId, user, CohortAccess::canWriteContents);
		return new StorageView(contents.sumSizeBytes(cohortId), CourseContent.MAX_COHORT_BYTES);
	}

	private static ProblemException noSuchFile() {
		return new ProblemException(ProblemType.NOT_FOUND, "No existe ese archivo.");
	}
}
