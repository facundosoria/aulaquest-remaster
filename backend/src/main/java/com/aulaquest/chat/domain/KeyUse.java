package com.aulaquest.chat.domain;

import java.time.Instant;
import java.util.Objects;

import com.aulaquest.platform.spi.tenant.GlobalEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * El id de una clave con la que la instalación escribió (o pudo escribir) mensajes. Solo el id: sirve para avisar al
 * arrancar si falta una, sin recorrer la tabla de mensajes.
 */
@Entity(name = "ChatKeyUse")
@Table(name = "chat_key_use")
@GlobalEntity("Las claves son de la instalación, no de una organización.")
public class KeyUse {

	@Id
	@Column(name = "key_id", length = 32)
	private String keyId;

	@Column(name = "first_used_at", nullable = false, updatable = false)
	private Instant firstUsedAt;

	protected KeyUse() {
	}

	public KeyUse(String keyId, Instant firstUsedAt) {
		this.keyId = Objects.requireNonNull(keyId);
		this.firstUsedAt = Objects.requireNonNull(firstUsedAt);
	}

	public String keyId() {
		return keyId;
	}
}
