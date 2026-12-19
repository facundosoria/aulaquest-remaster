package com.aulaquest.courses.domain;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.courses.spi.StaffRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;

/** Una cuenta que da una cohorte, con su papel. Se crea y se quita solo desde {@link Cohort}. */
@Entity
@Table(name = "courses_cohort_professor")
public class CohortProfessor {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "cohort_id", nullable = false, updatable = false)
	private Cohort cohort;

	@Column(name = "account_id", nullable = false, updatable = false)
	private UUID accountId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private StaffRole role;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected CohortProfessor() {
	}

	CohortProfessor(Cohort cohort, UUID accountId, StaffRole role, Instant now) {
		this.cohort = cohort;
		this.accountId = accountId;
		this.role = role;
		this.createdAt = now;
	}

	void changeRole(StaffRole role) {
		this.role = role;
	}

	public UUID cohortId() {
		return cohort.id();
	}

	public UUID accountId() {
		return accountId;
	}

	public StaffRole role() {
		return role;
	}

	public Instant createdAt() {
		return createdAt;
	}
}
