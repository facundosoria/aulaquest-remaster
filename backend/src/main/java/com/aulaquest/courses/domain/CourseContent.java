package com.aulaquest.courses.domain;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.courses.domain.rules.ContentText;
import com.aulaquest.courses.domain.rules.LinkRules;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.TenantId;

/** Un contenido de una sección del material. Se ve o no según su sección. */
@Entity
@Table(name = "courses_content")
public class CourseContent {

	/** Por sección. */
	public static final int MAX_PER_SECTION = 100;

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
		CourseContent content = new CourseContent();
		content.cohortId = section.cohortId();
		content.sectionId = section.id();
		content.kind = ContentKind.LINK;
		content.position = position;
		content.createdAt = now;
		content.createdBy = by;
		content.updateLink(title, description, url, by, now);
		return content;
	}

	public void updateLink(String newTitle, String newDescription, String newUrl, UUID by, Instant now) {
		this.title = ContentText.title(newTitle);
		this.description = ContentText.description(newDescription);
		this.url = LinkRules.url(newUrl);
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
}
