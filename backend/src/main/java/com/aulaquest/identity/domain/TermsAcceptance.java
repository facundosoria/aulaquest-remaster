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

/** La constancia de que una cuenta aceptó una versión. Solo se inserta. */
@Entity
@Table(name = "identity_terms_acceptance")
public class TermsAcceptance {

	public enum Step {
		/** Al activar la cuenta. */
		ACTIVATION,
		/** Con la sesión abierta. */
		SESSION,
		/** En el mismo pedido de publicarla. */
		PUBLICATION
	}

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "account_id", nullable = false, updatable = false)
	private UUID accountId;

	@Column(name = "version_id", nullable = false, updatable = false)
	private UUID versionId;

	@Column(nullable = false, updatable = false)
	private int number;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false)
	private Step step;

	@Column(name = "accepted_at", nullable = false, updatable = false)
	private Instant acceptedAt;

	protected TermsAcceptance() {
	}

	public TermsAcceptance(UUID accountId, TermsVersion version, Step step, Instant now) {
		this.accountId = accountId;
		this.versionId = version.id();
		this.number = version.number();
		this.step = step;
		this.acceptedAt = now;
	}

	public int number() {
		return number;
	}

	public Instant acceptedAt() {
		return acceptedAt;
	}
}
