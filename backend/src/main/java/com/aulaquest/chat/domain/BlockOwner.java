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
 * La cuenta que bloquea, como fila para ordenar sus altas y bajas de bloqueos: se toma para escribir ({@code FOR
 * UPDATE}) antes de contar y guardar, así el tope de {@link Block#MAX_PER_ACCOUNT} no se pasa por dos pedidos a la
 * vez. Tiene la clave puesta por quien la crea ({@link Persistable}), como {@link ReadState}: sin eso Spring Data
 * guardaría con {@code merge} y la segunda creación a la vez no chocaría contra la clave.
 */
@Entity(name = "ChatBlockOwner")
@Table(name = "chat_block_owner")
public class BlockOwner implements Persistable<UUID> {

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

	protected BlockOwner() {
	}

	public BlockOwner(UUID accountId, Instant now) {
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

	public Instant createdAt() {
		return createdAt;
	}
}
