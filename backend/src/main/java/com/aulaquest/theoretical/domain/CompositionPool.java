package com.aulaquest.theoretical.domain;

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

/** Un grupo de una composición: sortea {@code drawCount} de sus preguntas en cada intento. Se reemplaza, no se edita. */
@Entity
@Immutable
@Table(name = "theoretical_composition_pool")
public class CompositionPool {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "composition_id", nullable = false, updatable = false)
	private UUID compositionId;

	@Column(nullable = false, updatable = false, length = 40)
	private String key;

	@Column(name = "draw_count", nullable = false, updatable = false)
	private int drawCount;

	protected CompositionPool() {
	}

	public CompositionPool(UUID compositionId, String key, int drawCount) {
		this.compositionId = Objects.requireNonNull(compositionId);
		this.key = Objects.requireNonNull(key);
		this.drawCount = drawCount;
	}

	public UUID id() {
		return id;
	}

	public String key() {
		return key;
	}

	public int drawCount() {
		return drawCount;
	}
}
