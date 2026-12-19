package com.aulaquest.identity.domain;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.platform.spi.tenant.GlobalEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Una entrada de una cuenta desde un dispositivo. Vive mientras se siga renovando.
 *
 * <p>Se inserta y se lee como objeto; renovarla y cerrarla son actualizaciones directas (ver
 * {@code Sessions}), para que dos pestañas renovando a la vez no choquen.
 */
@Entity
@GlobalEntity("Se busca por el id que viene en el token, antes de saber de qué organización es.")
@Table(name = "identity_session")
public class Session {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "account_id", nullable = false, updatable = false)
	private UUID accountId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "refreshed_at", nullable = false)
	private Instant refreshedAt;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	@Column(name = "revoked_at")
	private Instant revokedAt;

	@Column(name = "revoked_reason")
	private String revokedReason;

	protected Session() {
	}

	public Session(UUID organizationId, UUID accountId, Instant now, Instant expiresAt) {
		this.organizationId = organizationId;
		this.accountId = accountId;
		this.createdAt = now;
		this.refreshedAt = now;
		this.expiresAt = expiresAt;
	}

	public boolean isOpen(Instant now) {
		return revokedAt == null && now.isBefore(expiresAt);
	}

	public boolean belongsTo(UUID organizationId, UUID accountId) {
		return this.organizationId.equals(organizationId) && this.accountId.equals(accountId);
	}

	public UUID id() {
		return id;
	}

	public UUID organizationId() {
		return organizationId;
	}

	public UUID accountId() {
		return accountId;
	}
}
