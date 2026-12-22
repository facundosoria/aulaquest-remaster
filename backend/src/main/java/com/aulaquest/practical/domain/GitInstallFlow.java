package com.aulaquest.practical.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.platform.spi.tenant.GlobalEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Un pedido de conexión con GitHub: el SHA-256 del {@code state} (el {@code state} no se guarda), quién lo pidió y
 * hasta cuándo vale. Sirve una sola vez y vence a los 15 minutos
 * ({@code services/backoffice/src/main/resources/application.properties:389}). Un pedido nuevo anula el pendiente.
 */
@Entity
@GlobalEntity("El callback de GitHub no tiene organización hasta leer el state: se busca por su hash, sin filtro.")
@Table(name = "practical_git_install_flow")
public class GitInstallFlow {

	public static final Duration TTL = Duration.ofMinutes(15);
	/** Un solo pendiente por organización. */
	public static final String PENDING_CONSTRAINT = "practical_git_install_flow_pending_key";

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "state_hash", nullable = false, updatable = false, length = 64)
	private String stateHash;

	@Column(name = "requested_by", nullable = false, updatable = false)
	private UUID requestedBy;

	@Column(name = "expires_at", nullable = false, updatable = false)
	private Instant expiresAt;

	@Column(name = "consumed_at")
	private Instant consumedAt;

	protected GitInstallFlow() {
	}

	/** @param stateHash el SHA-256 del {@code state} en hexadecimal */
	public GitInstallFlow(UUID organizationId, String stateHash, UUID requestedBy, Instant now) {
		if (stateHash == null || stateHash.length() != 64) {
			throw new IllegalArgumentException("El hash del state son 64 hexadecimales.");
		}
		this.organizationId = Objects.requireNonNull(organizationId);
		this.stateHash = stateHash;
		this.requestedBy = Objects.requireNonNull(requestedBy);
		this.expiresAt = now.plus(TTL);
	}

	/** Sin usar ni anular, y todavía no vencido: a la hora justa del vencimiento ya no vale. */
	public boolean isUsable(Instant now) {
		return consumedAt == null && now.isBefore(expiresAt);
	}

	/** Lo usa el callback, una sola vez. */
	public void consume(Instant now) {
		if (!isUsable(now)) {
			throw new IllegalStateException("El flujo " + id + " ya se usó, se anuló o venció.");
		}
		this.consumedAt = now;
	}

	/** Lo reemplaza un pedido nuevo; uno ya usado o anulado queda como estaba. */
	public void annul(Instant now) {
		if (consumedAt == null) {
			this.consumedAt = Objects.requireNonNull(now);
		}
	}

	public UUID id() {
		return id;
	}

	public UUID organizationId() {
		return organizationId;
	}

	public String stateHash() {
		return stateHash;
	}

	public UUID requestedBy() {
		return requestedBy;
	}

	public Instant expiresAt() {
		return expiresAt;
	}

	public Instant consumedAt() {
		return consumedAt;
	}
}
