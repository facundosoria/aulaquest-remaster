package com.aulaquest.theoretical.domain;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.TenantId;

/** Una pregunta de una composición: la versión que se usa, cuánto vale y su grupo, si sale por sorteo. */
@Entity
@Immutable
@Table(name = "theoretical_composition_entry")
public class CompositionEntry {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "composition_id", nullable = false, updatable = false)
	private UUID compositionId;

	@Column(nullable = false, updatable = false)
	private int position;

	@Column(name = "question_version_id", nullable = false, updatable = false)
	private UUID questionVersionId;

	@Column(nullable = false, updatable = false, precision = 5, scale = 2)
	private BigDecimal points;

	@Column(name = "pool_id", updatable = false)
	private UUID poolId;

	protected CompositionEntry() {
	}

	public CompositionEntry(UUID compositionId, int position, UUID questionVersionId, BigDecimal points, UUID poolId) {
		this.compositionId = Objects.requireNonNull(compositionId);
		this.position = position;
		this.questionVersionId = Objects.requireNonNull(questionVersionId);
		this.points = Objects.requireNonNull(points);
		this.poolId = poolId;
	}

	public int position() {
		return position;
	}

	public UUID questionVersionId() {
		return questionVersionId;
	}

	public BigDecimal points() {
		return points;
	}

	public UUID poolId() {
		return poolId;
	}
}
