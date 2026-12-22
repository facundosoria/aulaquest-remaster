package com.aulaquest.chat.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.chat.domain.rules.PairKey;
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
 * Una sala: la de una cohorte (una por cohorte) o un directo entre dos cuentas (uno por par). Numera sus
 * mensajes sin saltos: {@link #nextSeq} da el siguiente y solo se llama con la sala bloqueada y releída
 * ({@code RowLocks.lockRoom}), que es lo que hace que el número siga el orden en que se confirman los mensajes.
 *
 * <p>No guarda quién puede escribir: eso se le pregunta a {@code courses} y al bloqueo en cada pedido
 * ({@code ChatAccess}).
 */
@Entity(name = "ChatRoom")
@Table(name = "chat_room")
public class Room {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 10)
	private RoomKind kind;

	@Column(name = "cohort_id", updatable = false)
	private UUID cohortId;

	/** En un directo, el menor de los dos ids (en el orden de PostgreSQL, ver {@link PairKey}). */
	@Column(name = "account_low", updatable = false)
	private UUID accountLow;

	@Column(name = "account_high", updatable = false)
	private UUID accountHigh;

	@Column(name = "last_seq", nullable = false)
	private long lastSeq;

	@Column(name = "last_message_at")
	private Instant lastMessageAt;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected Room() {
	}

	private Room(RoomKind kind, UUID cohortId, PairKey pair, Instant now) {
		this.kind = kind;
		this.cohortId = cohortId;
		this.accountLow = pair == null ? null : pair.low();
		this.accountHigh = pair == null ? null : pair.high();
		this.lastSeq = 0;
		this.createdAt = Objects.requireNonNull(now);
	}

	/** La sala de una cohorte, sin mensajes. */
	public static Room forCohort(UUID cohortId, Instant now) {
		return new Room(RoomKind.COHORT, Objects.requireNonNull(cohortId), null, now);
	}

	/** El directo de un par, sin mensajes. */
	public static Room direct(PairKey pair, Instant now) {
		return new Room(RoomKind.DIRECT, null, Objects.requireNonNull(pair), now);
	}

	/**
	 * El número del mensaje que sigue: sube el último y deja la hora del último mensaje. Sin saltos: el que se
	 * pide es el último más uno. Se llama con la sala bloqueada y releída y con la hora tomada después del
	 * bloqueo.
	 */
	public long nextSeq(Instant now) {
		Objects.requireNonNull(now);
		lastSeq++;
		if (lastMessageAt == null || now.isAfter(lastMessageAt)) {
			lastMessageAt = now;
		}
		return lastSeq;
	}

	public boolean isCohort() {
		return kind == RoomKind.COHORT;
	}

	public boolean isDirect() {
		return kind == RoomKind.DIRECT;
	}

	/** El par de un directo; las salas de una cohorte no tienen. */
	public PairKey pair() {
		if (kind != RoomKind.DIRECT) {
			throw new IllegalStateException("La sala de una cohorte no tiene par");
		}
		return new PairKey(accountLow, accountHigh);
	}

	public UUID id() {
		return id;
	}

	public RoomKind kind() {
		return kind;
	}

	/** La cohorte de una sala de cohorte; nulo en un directo. */
	public UUID cohortId() {
		return cohortId;
	}

	public long lastSeq() {
		return lastSeq;
	}

	public Instant lastMessageAt() {
		return lastMessageAt;
	}

	public Instant createdAt() {
		return createdAt;
	}
}
