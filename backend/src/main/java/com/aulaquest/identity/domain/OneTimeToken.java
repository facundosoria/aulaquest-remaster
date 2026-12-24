package com.aulaquest.identity.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.aulaquest.platform.spi.tenant.GlobalEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * El token de un enlace que se manda por correo y sirve una sola vez. En la base queda su hash.
 */
@Entity
@GlobalEntity("Se busca por el hash del token, que es todo lo que trae el enlace.")
@Table(name = "identity_one_time_token")
public class OneTimeToken {

	public enum Purpose {
		PASSWORD_RESET(Duration.ofMinutes(15)),
		/** El enlace de una invitación: la persona elige su clave. */
		ACTIVATION(Duration.ofDays(7)),
		/** El código que emite quien opera el servidor para un administrador que perdió su correo. */
		ADMIN_RECOVERY(Duration.ofMinutes(15));

		private final Duration ttl;

		Purpose(Duration ttl) {
			this.ttl = ttl;
		}

		public Duration ttl() {
			return ttl;
		}
	}

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "account_id", nullable = false, updatable = false)
	private UUID accountId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false)
	private Purpose purpose;

	@Column(name = "token_hash", nullable = false, updatable = false)
	private String tokenHash;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "expires_at", nullable = false, updatable = false)
	private Instant expiresAt;

	@Column(name = "used_at")
	private Instant usedAt;

	protected OneTimeToken() {
	}

	public OneTimeToken(UUID organizationId, UUID accountId, Purpose purpose, String plainToken, Instant now) {
		this.organizationId = organizationId;
		this.accountId = accountId;
		this.purpose = purpose;
		this.tokenHash = SecretToken.hash(plainToken);
		this.createdAt = now;
		this.expiresAt = now.plus(purpose.ttl);
	}

	public boolean isUsable(Purpose wanted, Instant now) {
		return purpose == wanted && usedAt == null && now.isBefore(expiresAt);
	}

	public void use(Instant now) {
		this.usedAt = now;
	}

	public UUID organizationId() {
		return organizationId;
	}

	public UUID accountId() {
		return accountId;
	}
}
