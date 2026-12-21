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

/** Una línea del registro de moderación: quién hizo qué sobre qué, cuándo y con qué motivo. Nunca se cambia. */
@Entity(name = "CommunityModerationAction")
@Table(name = "community_moderation_action")
public class ModerationAction {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(name = "post_id", nullable = false, updatable = false)
	private UUID postId;

	@Enumerated(EnumType.STRING)
	@Column(name = "target_type", nullable = false, updatable = false, length = 10)
	private TargetType targetType;

	@Column(name = "target_id", nullable = false, updatable = false)
	private UUID targetId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 10)
	private ModerationKind action;

	@Column(updatable = false, length = 500)
	private String reason;

	@Column(name = "actor_id", nullable = false, updatable = false)
	private UUID actorId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected ModerationAction() {
	}

	public ModerationAction(UUID cohortId, UUID postId, TargetType targetType, UUID targetId, ModerationKind action,
			String reason, UUID actorId, Instant now) {
		this.cohortId = Objects.requireNonNull(cohortId);
		this.postId = Objects.requireNonNull(postId);
		this.targetType = Objects.requireNonNull(targetType);
		this.targetId = Objects.requireNonNull(targetId);
		this.action = Objects.requireNonNull(action);
		this.reason = reason;
		this.actorId = Objects.requireNonNull(actorId);
		this.createdAt = Objects.requireNonNull(now);
	}

	public UUID id() {
		return id;
	}

	public UUID cohortId() {
		return cohortId;
	}

	public UUID postId() {
		return postId;
	}

	public TargetType targetType() {
		return targetType;
	}

	public UUID targetId() {
		return targetId;
	}

	public ModerationKind action() {
		return action;
	}

	public String reason() {
		return reason;
	}

	public UUID actorId() {
		return actorId;
	}

	public Instant createdAt() {
		return createdAt;
	}
}
