package com.aulaquest.community.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;

/** Una etiqueta de una cohorte. Se guarda con el nombre ya normalizado ({@code TagNames}), que es único en la cohorte. */
@Entity(name = "CommunityTag")
@Table(name = "community_tag")
public class Tag {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(nullable = false, updatable = false, length = 50)
	private String name;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected Tag() {
	}

	public Tag(UUID cohortId, String name, Instant now) {
		this.cohortId = Objects.requireNonNull(cohortId);
		this.name = Objects.requireNonNull(name);
		this.createdAt = Objects.requireNonNull(now);
	}

	public UUID id() {
		return id;
	}

	public UUID cohortId() {
		return cohortId;
	}

	public String name() {
		return name;
	}
}
