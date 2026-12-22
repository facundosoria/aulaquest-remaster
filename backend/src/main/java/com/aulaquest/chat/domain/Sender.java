package com.aulaquest.chat.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.hibernate.annotations.TenantId;
import org.springframework.data.domain.Persistable;

/**
 * La cuenta que manda mensajes, como fila para ordenar sus envíos: se toma para escribir ({@code FOR UPDATE}) antes
 * de contar sus mensajes de los últimos 5 segundos y guardar el nuevo, así el tope de envío no se pasa por dos pedidos
 * a la vez, aunque sean en salas distintas. Tiene la clave puesta por quien la crea ({@link Persistable}), como
 * {@link BlockOwner}: sin eso Spring Data guardaría con {@code merge} y la segunda creación a la vez no chocaría contra
 * la clave.
 */
@Entity(name = "ChatSender")
@Table(name = "chat_sender")
public class Sender implements Persistable<UUID> {

	@Id
	@Column(name = "account_id", nullable = false, updatable = false)
	private UUID accountId;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Transient
	private boolean stored;

	protected Sender() {
	}

	public Sender(UUID accountId, Instant now) {
		this.accountId = Objects.requireNonNull(accountId);
		this.createdAt = Objects.requireNonNull(now);
	}

	@Override
	public UUID getId() {
		return accountId;
	}

	@Override
	public boolean isNew() {
		return !stored;
	}

	@PostPersist
	@PostLoad
	void stored() {
		stored = true;
	}

	public UUID accountId() {
		return accountId;
	}
}
