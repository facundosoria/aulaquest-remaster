package com.aulaquest.courses.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;

/** Quién retiró una inscripción, cuándo y por qué. No se cambia ni se borra. */
@Entity
@Table(name = "courses_enrollment_withdrawal")
public class EnrollmentWithdrawal {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "enrollment_id", nullable = false, updatable = false)
	private UUID enrollmentId;

	@Column(nullable = false, updatable = false)
	private String reason;

	@Column(name = "withdrawn_by", nullable = false, updatable = false)
	private UUID withdrawnBy;

	@Column(name = "withdrawn_at", nullable = false, updatable = false)
	private Instant withdrawnAt;

	protected EnrollmentWithdrawal() {
	}

	EnrollmentWithdrawal(UUID enrollmentId, String reason, UUID withdrawnBy, Instant withdrawnAt) {
		this.enrollmentId = enrollmentId;
		this.reason = reason;
		this.withdrawnBy = withdrawnBy;
		this.withdrawnAt = withdrawnAt;
	}

	public UUID enrollmentId() {
		return enrollmentId;
	}

	public String reason() {
		return reason;
	}

	public UUID withdrawnBy() {
		return withdrawnBy;
	}

	public Instant withdrawnAt() {
		return withdrawnAt;
	}
}
