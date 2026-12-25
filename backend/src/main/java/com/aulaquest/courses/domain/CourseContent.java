package com.aulaquest.courses.domain;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.courses.domain.rules.ContentText;
import com.aulaquest.courses.domain.rules.LinkRules;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.files.FileType;
import com.aulaquest.platform.spi.files.StoredFile;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

/** Un contenido de una sección del material. Se ve o no según su sección. */
@Entity
@Table(name = "courses_content")
public class CourseContent {

	/** Por sección. */
	public static final int MAX_PER_SECTION = 100;
	/** Cada archivo, y todos los de una cohorte juntos. */
	public static final long MAX_FILE_BYTES = 20L * 1024 * 1024;
	public static final long MAX_COHORT_BYTES = 500L * 1024 * 1024;

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Version
	private int version;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(name = "section_id", nullable = false, updatable = false)
	private UUID sectionId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false)
	private ContentKind kind;

	@Column(nullable = false)
	private String title;

	@Column
	private String description;

	@Column(nullable = false)
	private int position;

	@Column
	private String url;

	@Column(name = "file_id", updatable = false)
	private UUID fileId;

	@Column(name = "file_name", updatable = false)
	private String fileName;

	@Column(name = "media_type", updatable = false)
	private String mediaType;

	@Column(name = "size_bytes", updatable = false)
	private Long sizeBytes;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(updatable = false)
	private String sha256;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "created_by", nullable = false, updatable = false)
	private UUID createdBy;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Column(name = "updated_by", nullable = false)
	private UUID updatedBy;

	protected CourseContent() {
	}

	public static CourseContent link(CourseSection section, String title, String description, String url, int position,
			UUID by, Instant now) {
		CourseContent content = in(section, ContentKind.LINK, position, by, now);
		content.update(title, description, url, by, now);
		return content;
	}

	/** Un archivo ya guardado. No se reemplaza: nada de él cambia después. */
	public static CourseContent file(CourseSection section, String title, String description, StoredFile stored,
			String fileName, FileType type, int position, UUID by, Instant now) {
		CourseContent content = in(section, ContentKind.FILE, position, by, now);
		content.fileId = stored.id();
		content.sizeBytes = stored.size();
		content.sha256 = stored.sha256();
		content.fileName = fileName;
		content.mediaType = type.mediaType();
		content.update(title, description, null, by, now);
		return content;
	}

	private static CourseContent in(CourseSection section, ContentKind kind, int position, UUID by, Instant now) {
		CourseContent content = new CourseContent();
		content.cohortId = section.cohortId();
		content.sectionId = section.id();
		content.kind = kind;
		content.position = position;
		content.createdAt = now;
		content.createdBy = by;
		return content;
	}

	/** De un archivo cambian el título y la descripción; {@code newUrl} es solo de un enlace. */
	public void update(String newTitle, String newDescription, String newUrl, UUID by, Instant now) {
		if (kind == ContentKind.FILE && newUrl != null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Un archivo no lleva enlace.");
		}
		this.title = ContentText.title(newTitle);
		this.description = ContentText.description(newDescription);
		this.url = kind == ContentKind.LINK ? LinkRules.url(newUrl) : null;
		this.updatedBy = by;
		this.updatedAt = now;
	}

	/** El lugar que le toca en un orden nuevo. Si cambia, cambia la versión. */
	public void moveTo(int newPosition, UUID by, Instant now) {
		if (position != newPosition) {
			this.position = newPosition;
			this.updatedBy = by;
			this.updatedAt = now;
		}
	}

	public UUID id() {
		return id;
	}

	public int version() {
		return version;
	}

	public UUID sectionId() {
		return sectionId;
	}

	public ContentKind kind() {
		return kind;
	}

	public String title() {
		return title;
	}

	public String description() {
		return description;
	}

	public String url() {
		return url;
	}

	public UUID cohortId() {
		return cohortId;
	}

	public UUID fileId() {
		return fileId;
	}

	public String fileName() {
		return fileName;
	}

	public String mediaType() {
		return mediaType;
	}

	public Long sizeBytes() {
		return sizeBytes;
	}
}
