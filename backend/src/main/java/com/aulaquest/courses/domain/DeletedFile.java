package com.aulaquest.courses.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;

/** La anotación de un archivo cuyo contenido se borró: de la fecha salen sus 7 días en el disco. */
@Entity
@Table(name = "courses_deleted_file")
public class DeletedFile {

	@Id
	@Column(name = "file_id")
	private UUID fileId;

	@TenantId
	@Column(name = "organization_id", updatable = false)
	private UUID organizationId;

	@Column(name = "cohort_id", updatable = false)
	private UUID cohortId;

	@Column(name = "deleted_at", updatable = false)
	private Instant deletedAt;

	protected DeletedFile() {
	}

	/** @param content un contenido de tipo archivo que se está borrando */
	public static DeletedFile of(CourseContent content, Instant now) {
		DeletedFile deleted = new DeletedFile();
		deleted.fileId = content.fileId();
		deleted.cohortId = content.cohortId();
		deleted.deletedAt = now;
		return deleted;
	}

	public UUID fileId() {
		return fileId;
	}

	public Instant deletedAt() {
		return deletedAt;
	}
}
