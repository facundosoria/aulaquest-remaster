package com.aulaquest.reporting.domain;

import java.time.Instant;
import java.util.Objects;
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

/** La constancia de que un hecho de otro módulo ya sumó en la actividad de un alumno. */
@Entity
@Table(name = "reporting_counted_fact")
public class CountedFact {

	/** Qué hecho: su referencia es el intento o el asiento de vidas. */
	public enum Kind {
		ATTEMPT_GRADED, LIVES_EXHAUSTED
	}

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 30)
	private Kind kind;

	@Column(name = "reference_id", nullable = false, updatable = false)
	private UUID referenceId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(name = "account_id", nullable = false, updatable = false)
	private UUID accountId;

	@Column(name = "counted_at", nullable = false, updatable = false)
	private Instant countedAt;

	protected CountedFact() {
	}

	public CountedFact(Kind kind, UUID referenceId, UUID cohortId, UUID accountId, Instant now) {
		this.kind = Objects.requireNonNull(kind);
		this.referenceId = Objects.requireNonNull(referenceId, "Falta la referencia");
		this.cohortId = Objects.requireNonNull(cohortId);
		this.accountId = Objects.requireNonNull(accountId);
		this.countedAt = Instants.micros(now);
	}

	/** Si la referencia se contó para ese alumno en esa cohorte. */
	public boolean isFor(UUID cohort, UUID account) {
		return cohortId.equals(cohort) && accountId.equals(account);
	}
}
