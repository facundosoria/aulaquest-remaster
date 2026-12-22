package com.aulaquest.chat.domain;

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

/** Una cuenta bloqueó a otra. Dirigido: lo que se comprueba es si hay uno en cualquiera de los dos sentidos. */
@Entity(name = "ChatBlock")
@Table(name = "chat_block")
public class Block {

	/** Bloqueos por cuenta. */
	public static final int MAX_PER_ACCOUNT = 500;

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "blocker_id", nullable = false, updatable = false)
	private UUID blockerId;

	@Column(name = "blocked_id", nullable = false, updatable = false)
	private UUID blockedId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected Block() {
	}

	public Block(UUID blockerId, UUID blockedId, Instant now) {
		if (Objects.requireNonNull(blockerId).equals(Objects.requireNonNull(blockedId))) {
			throw new IllegalArgumentException("Nadie se bloquea a sí mismo");
		}
		this.blockerId = blockerId;
		this.blockedId = blockedId;
		this.createdAt = Objects.requireNonNull(now);
	}

	public UUID id() {
		return id;
	}

	public UUID blockerId() {
		return blockerId;
	}

	public UUID blockedId() {
		return blockedId;
	}

	public Instant createdAt() {
		return createdAt;
	}
}
