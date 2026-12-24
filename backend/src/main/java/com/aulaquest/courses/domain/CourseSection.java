package com.aulaquest.courses.domain;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.courses.domain.rules.ContentText;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.TenantId;

/** Una sección del material de una cohorte. Nace oculta: el alumno la ve cuando se la hace visible. */
@Entity
@Table(name = "courses_section")
public class CourseSection {

	/** Por cohorte. */
	public static final int MAX_PER_COHORT = 100;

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

	@Column(nullable = false)
	private String title;

	@Column
	private String description;

	@Column(nullable = false)
	private int position;

	@Column(nullable = false)
	private boolean visible;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "created_by", nullable = false, updatable = false)
	private UUID createdBy;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Column(name = "updated_by", nullable = false)
	private UUID updatedBy;

	protected CourseSection() {
	}

	public CourseSection(UUID cohortId, String title, String description, int position, UUID by, Instant now) {
		this.cohortId = cohortId;
		this.position = position;
		this.createdAt = now;
		this.createdBy = by;
		update(title, description, false, by, now);
	}

	public void update(String newTitle, String newDescription, boolean newVisible, UUID by, Instant now) {
		this.title = ContentText.title(newTitle);
		this.description = ContentText.description(newDescription);
		this.visible = newVisible;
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

	public UUID cohortId() {
		return cohortId;
	}

	public String title() {
		return title;
	}

	public String description() {
		return description;
	}

	public int position() {
		return position;
	}

	public boolean isVisible() {
		return visible;
	}
}
