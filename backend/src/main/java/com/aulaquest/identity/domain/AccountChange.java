package com.aulaquest.identity.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;

/** La constancia de quién le hizo qué a una cuenta, y cuándo. Se inserta y no se toca más. */
@Entity
@Table(name = "identity_account_change")
public class AccountChange {

	public enum Action {
		SUSPENDED,
		REACTIVATED,
		DEACTIVATED,
		ROLE_CHANGED,
		ACCESS_RECOVERY_ISSUED,
		ACCESS_RECOVERY_USED,
		NAME_CHANGED
	}

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	/** Nulo: lo hizo quien opera el servidor. Los valores son estados o, al cambiar el rol, roles. */
	@Column(name = "actor_id", updatable = false)
	private UUID actorId;

	@Column(name = "account_id", nullable = false, updatable = false)
	private UUID accountId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false)
	private Action action;

	@Column(name = "previous_value", updatable = false)
	private String previousValue;

	@Column(name = "new_value", updatable = false)
	private String newValue;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected AccountChange() {
	}

	/** La organización es la del hilo, y la pone Hibernate al guardar. */
	public AccountChange(UUID actorId, UUID accountId, Action action, String previousValue, String newValue,
			Instant now) {
		this.actorId = actorId;
		this.accountId = accountId;
		this.action = action;
		this.previousValue = previousValue;
		this.newValue = newValue;
		this.createdAt = now;
	}

	public UUID actorId() {
		return actorId;
	}
}
