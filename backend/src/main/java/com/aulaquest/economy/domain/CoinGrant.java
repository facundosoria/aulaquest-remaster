package com.aulaquest.economy.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.economy.domain.rules.GrantConcept;
import com.aulaquest.economy.domain.rules.GrantOperation;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.hibernate.annotations.TenantId;
import org.springframework.data.domain.Persistable;

/**
 * Un ajuste manual de monedas a uno o varios alumnos. El id lo pone quien lo pide: repetir el pedido
 * con el mismo id y los mismos datos ({@code requestHash}) devuelve lo mismo. Los asientos de los que
 * lo recibieron llevan este id como referencia; los que no, quedan en {@code skipped} con su motivo.
 *
 * <p>Uno nuevo siempre se inserta ({@link Persistable}): con el id puesto por quien llama, guardarlo haría
 * {@code merge}, y un segundo pedido con el mismo id que llega después de que el primero confirmó copiaría
 * la fila del primero en vez de chocar contra la clave ({@code idempotencia-con-huecos}).
 */
@Entity
@Table(name = "economy_coin_grant")
public class CoinGrant implements Persistable<UUID> {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 10)
	private GrantOperation operation;

	@Column(nullable = false, updatable = false, precision = 12, scale = 2)
	private BigDecimal amount;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 30)
	private GrantConcept concept;

	@Column(updatable = false, length = 100)
	private String reason;

	@Column(name = "request_hash", nullable = false, updatable = false, length = 64)
	private String requestHash;

	@Column(nullable = false)
	private String skipped;

	@Column(name = "requested_by", nullable = false, updatable = false)
	private UUID requestedBy;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Transient
	private boolean stored;

	protected CoinGrant() {
	}

	public CoinGrant(UUID id, UUID cohortId, GrantOperation operation, BigDecimal amount, GrantConcept concept,
			String reason, String requestHash, UUID requestedBy, Instant createdAt) {
		this.id = Objects.requireNonNull(id);
		this.cohortId = Objects.requireNonNull(cohortId);
		this.operation = Objects.requireNonNull(operation);
		this.amount = Objects.requireNonNull(amount);
		this.concept = Objects.requireNonNull(concept);
		this.reason = reason;
		this.requestHash = Objects.requireNonNull(requestHash);
		this.requestedBy = Objects.requireNonNull(requestedBy);
		this.createdAt = Objects.requireNonNull(createdAt);
		this.skipped = "";
	}

	/** A quién no se le aplicó, en el orden del pedido. */
	public void skipped(Map<UUID, SkipReason> notApplied) {
		StringBuilder lines = new StringBuilder();
		notApplied.forEach((student, why) -> lines.append(student).append(' ').append(why).append('\n'));
		skipped = lines.toString();
	}

	public Map<UUID, SkipReason> skipped() {
		Map<UUID, SkipReason> notApplied = new LinkedHashMap<>();
		for (String line : skipped.split("\n")) {
			if (!line.isBlank()) {
				String[] parts = line.split(" ");
				notApplied.put(UUID.fromString(parts[0]), SkipReason.valueOf(parts[1]));
			}
		}
		return notApplied;
	}

	/** Si es el mismo pedido: misma cohorte y mismos datos. */
	public boolean sameRequest(UUID cohort, String hash) {
		return cohortId.equals(cohort) && requestHash.equals(hash);
	}

	public UUID id() {
		return id;
	}

	@Override
	public UUID getId() {
		return id;
	}

	/** Nuevo hasta que se inserta o se lee de la base: guardarlo nuevo es un {@code INSERT}, nunca un {@code merge}. */
	@Override
	public boolean isNew() {
		return !stored;
	}

	@PostPersist
	@PostLoad
	void stored() {
		stored = true;
	}

	public UUID cohortId() {
		return cohortId;
	}

	public GrantOperation operation() {
		return operation;
	}

	public BigDecimal amount() {
		return amount;
	}

	public GrantConcept concept() {
		return concept;
	}

	public String reason() {
		return reason;
	}

	public UUID requestedBy() {
		return requestedBy;
	}

	public List<UUID> skippedStudents() {
		return new ArrayList<>(skipped().keySet());
	}
}
