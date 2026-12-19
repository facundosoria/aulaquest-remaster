package com.aulaquest.identity.domain;

import java.time.Duration;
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
 * Un token de renovación de una sesión. Sirve una vez: al usarlo se entrega otro. En la base queda
 * solo su hash, así que quien lea la tabla no puede renovar la sesión de nadie.
 */
@Entity
@GlobalEntity("Se busca por el hash del token, antes de saber de qué organización es.")
@Table(name = "identity_refresh_token")
public class RefreshToken {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "session_id", nullable = false, updatable = false)
	private UUID sessionId;

	@Column(name = "token_hash", nullable = false, updatable = false)
	private String tokenHash;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "used_at")
	private Instant usedAt;

	protected RefreshToken() {
	}

	public RefreshToken(UUID sessionId, String plainToken, Instant now) {
		this.sessionId = sessionId;
		this.tokenHash = hash(plainToken);
		this.createdAt = now;
	}

	/** Un token nuevo, en claro: es lo único que viaja al navegador. */
	public static String newPlainToken() {
		return SecretToken.newValue();
	}

	public static String hash(String plainToken) {
		return SecretToken.hash(plainToken);
	}

	/** Qué hacer cuando alguien presenta este token. */
	public Use useAt(Instant now, Duration reuseGrace) {
		return Use.of(usedAt, now, reuseGrace);
	}

	public enum Use {
		/** Uso normal. */
		FIRST,
		/** Ya se usó hace instantes: son dos pestañas renovando a la vez. Se acepta. */
		WITHIN_GRACE,
		/** Ya se usó hace rato: alguien más tiene una copia. Se cierra la sesión. */
		REUSE;

		/** @param usedAt cuándo se usó por primera vez; {@code null} si nunca */
		static Use of(Instant usedAt, Instant now, Duration reuseGrace) {
			if (usedAt == null) {
				return FIRST;
			}
			return now.isAfter(usedAt.plus(reuseGrace)) ? REUSE : WITHIN_GRACE;
		}
	}

	public UUID id() {
		return id;
	}

	public UUID sessionId() {
		return sessionId;
	}
}
