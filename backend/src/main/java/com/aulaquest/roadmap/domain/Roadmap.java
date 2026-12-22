package com.aulaquest.roadmap.domain;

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

/**
 * El camino de una cohorte: uno por cohorte. <i>Cambia</i>: el viejo admitía varios con uno principal
 * ({@code services/roadmap/src/main/resources/db/migration/V27__roadmap_many_per_course.sql}); varios caminos vuelven con
 * {@code roadmap-estructura}. Nace con la primera sección y no se borra. Su fila es la que bloquea toda escritura de
 * la estructura del camino.
 */
@Entity(name = "RoadmapRoadmap")
@Table(name = "roadmap_roadmap")
public class Roadmap {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Roadmap() {
	}

	public Roadmap(UUID cohortId, Instant now) {
		this.cohortId = Objects.requireNonNull(cohortId);
		this.createdAt = Objects.requireNonNull(now);
		this.updatedAt = now;
	}

	/** Cambió algo de su estructura. */
	public void touch(Instant now) {
		this.updatedAt = Objects.requireNonNull(now);
	}

	public UUID id() {
		return id;
	}

	public UUID cohortId() {
		return cohortId;
	}

	public Instant createdAt() {
		return createdAt;
	}

	public Instant updatedAt() {
		return updatedAt;
	}
}
