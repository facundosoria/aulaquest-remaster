package com.aulaquest.roadmap.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.roadmap.spi.XpSource;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.TenantId;

/**
 * XP que acreditó otro módulo por {@code roadmap.spi.XpCredits}: una vez por referencia, de 1 a 1.000.000
 * ({@code services/roadmap/src/main/java/com/utn/tpi/roadmap/events/XpEventLimits.java:15},
 * {@code services/roadmap/src/main/resources/db/migration/V110__xp_movement_market_chest_source.sql:34}). Suma al nivel y
 * no a las reglas. No se cambia ni se borra.
 */
@Entity(name = "RoadmapXpCredit")
@Immutable
@Table(name = "roadmap_xp_credit")
public class XpCredit {

	public static final int MIN_XP = 1;
	public static final int MAX_XP = 1_000_000;

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(name = "student_id", nullable = false, updatable = false)
	private UUID studentId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private XpSource source;

	@Column(name = "reference_id", nullable = false, updatable = false)
	private UUID referenceId;

	@Column(nullable = false, updatable = false)
	private int xp;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected XpCredit() {
	}

	/** @throws IllegalArgumentException con XP fuera de 1 a 1.000.000 */
	public XpCredit(UUID cohortId, UUID studentId, XpSource source, UUID referenceId, int xp, Instant now) {
		if (xp < MIN_XP || xp > MAX_XP) {
			throw new IllegalArgumentException("La XP acreditada va de " + MIN_XP + " a " + MAX_XP + ": " + xp);
		}
		this.cohortId = Objects.requireNonNull(cohortId);
		this.studentId = Objects.requireNonNull(studentId);
		this.source = Objects.requireNonNull(source);
		this.referenceId = Objects.requireNonNull(referenceId);
		this.xp = xp;
		this.createdAt = Objects.requireNonNull(now);
	}

	/** Si es el mismo crédito que otro pedido con la misma referencia. */
	public boolean sameAs(UUID cohortId, UUID studentId, int xp) {
		return this.cohortId.equals(cohortId) && this.studentId.equals(studentId) && this.xp == xp;
	}

	public UUID id() {
		return id;
	}

	public UUID cohortId() {
		return cohortId;
	}

	public UUID studentId() {
		return studentId;
	}

	public XpSource source() {
		return source;
	}

	public UUID referenceId() {
		return referenceId;
	}

	public int xp() {
		return xp;
	}

	public Instant createdAt() {
		return createdAt;
	}
}
