package com.aulaquest.community.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;

/**
 * El voto de una persona sobre una publicación o una respuesta: {@code +1} o {@code -1}, uno solo por persona
 * y por cosa (único en la base). Retirarlo borra la fila. Se cambia con lo votado bloqueado.
 */
@Entity(name = "CommunityVote")
@Table(name = "community_vote")
public class Vote {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Enumerated(EnumType.STRING)
	@Column(name = "target_type", nullable = false, updatable = false, length = 10)
	private TargetType targetType;

	@Column(name = "target_id", nullable = false, updatable = false)
	private UUID targetId;

	@Column(name = "voter_id", nullable = false, updatable = false)
	private UUID voterId;

	@Column(nullable = false)
	private short value;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected Vote() {
	}

	public Vote(TargetType targetType, UUID targetId, UUID voterId, int value, Instant now) {
		if (targetType == TargetType.COMMENT) {
			throw new IllegalArgumentException("Un comentario no se vota");
		}
		this.targetType = targetType;
		this.targetId = Objects.requireNonNull(targetId);
		this.voterId = Objects.requireNonNull(voterId);
		this.createdAt = Objects.requireNonNull(now);
		change(value);
	}

	/** Cambia el sentido del voto. */
	public void change(int newValue) {
		if (newValue != 1 && newValue != -1) {
			throw new IllegalArgumentException("Un voto es 1 o -1");
		}
		this.value = (short) newValue;
	}

	public int value() {
		return value;
	}

	public UUID voterId() {
		return voterId;
	}

	public UUID targetId() {
		return targetId;
	}
}
