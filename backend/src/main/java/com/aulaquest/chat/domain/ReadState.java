package com.aulaquest.chat.domain;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.hibernate.annotations.TenantId;
import org.springframework.data.domain.Persistable;

/**
 * Hasta qué mensaje de una sala leyó una cuenta. Un número por persona y sala (no un recibo por mensaje); la marca no
 * retrocede.
 */
@Entity(name = "ChatReadState")
@Table(name = "chat_read_state")
@IdClass(ReadState.Key.class)
public class ReadState implements Persistable<ReadState.Key> {

	@Id
	@Column(name = "room_id", nullable = false, updatable = false)
	private UUID roomId;

	@Id
	@Column(name = "account_id", nullable = false, updatable = false)
	private UUID accountId;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "last_read_seq", nullable = false)
	private long lastReadSeq;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Transient
	private boolean stored;

	protected ReadState() {
	}

	public ReadState(UUID roomId, UUID accountId, long lastReadSeq, Instant now) {
		if (lastReadSeq < 0) {
			throw new IllegalArgumentException("Un número de mensaje no es negativo");
		}
		this.roomId = Objects.requireNonNull(roomId);
		this.accountId = Objects.requireNonNull(accountId);
		this.lastReadSeq = lastReadSeq;
		this.updatedAt = Objects.requireNonNull(now);
	}

	/** Sube la marca hasta ese número. Una menor o igual no cambia nada; devuelve si cambió. */
	public boolean advanceTo(long seq, Instant now) {
		if (seq <= lastReadSeq) {
			return false;
		}
		this.lastReadSeq = seq;
		this.updatedAt = Objects.requireNonNull(now);
		return true;
	}

	@Override
	public Key getId() {
		return new Key(roomId, accountId);
	}

	/** Nueva hasta que se inserta o se lee de la base: guardarla nueva es un {@code INSERT}, nunca un {@code merge}. */
	@Override
	public boolean isNew() {
		return !stored;
	}

	@PostPersist
	@PostLoad
	void stored() {
		stored = true;
	}

	public UUID roomId() {
		return roomId;
	}

	public UUID accountId() {
		return accountId;
	}

	public long lastReadSeq() {
		return lastReadSeq;
	}

	public Instant updatedAt() {
		return updatedAt;
	}

	/** La clave compuesta. */
	public static class Key implements Serializable {

		private UUID roomId;
		private UUID accountId;

		public Key() {
		}

		public Key(UUID roomId, UUID accountId) {
			this.roomId = roomId;
			this.accountId = accountId;
		}

		@Override
		public boolean equals(Object other) {
			return other instanceof Key key && Objects.equals(roomId, key.roomId)
					&& Objects.equals(accountId, key.accountId);
		}

		@Override
		public int hashCode() {
			return Objects.hash(roomId, accountId);
		}
	}
}
