package com.aulaquest.theoretical.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;

/**
 * El contenido de un desafío teórico: qué preguntas (entradas), qué grupos se sortean y si se mezcla. Se arma
 * entero de una vez mientras el desafío está en borrador; publicar lo congela y después no cambia
 * ({@code PLAN.md} §11 n.º 155). Las entradas y los grupos son filas aparte ({@link CompositionEntry},
 * {@link CompositionPool}).
 */
@Entity
@Table(name = "theoretical_composition")
public class Composition {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "challenge_id", nullable = false, updatable = false)
	private UUID challengeId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(name = "shuffle_questions", nullable = false)
	private boolean shuffleQuestions;

	@Column(name = "frozen_at")
	private Instant frozenAt;

	@Column(name = "updated_by", nullable = false)
	private UUID updatedBy;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Composition() {
	}

	public Composition(UUID challengeId, UUID cohortId, boolean shuffleQuestions, UUID by, Instant now) {
		this.challengeId = Objects.requireNonNull(challengeId);
		this.cohortId = Objects.requireNonNull(cohortId);
		this.shuffleQuestions = shuffleQuestions;
		this.updatedBy = Objects.requireNonNull(by);
		this.updatedAt = Objects.requireNonNull(now);
	}

	/** Se vuelve a armar: 409 si ya está congelada. Las entradas y los grupos los reemplaza quien llama. */
	public void replace(boolean shuffleQuestions, UUID by, Instant now) {
		requireEditable();
		this.shuffleQuestions = shuffleQuestions;
		this.updatedBy = Objects.requireNonNull(by);
		this.updatedAt = Objects.requireNonNull(now);
	}

	/** Al publicar el desafío. Congelarla otra vez no cambia la hora. */
	public void freeze(Instant now) {
		if (frozenAt == null) {
			frozenAt = Objects.requireNonNull(now);
		}
	}

	public void requireEditable() {
		if (isFrozen()) {
			throw new ProblemException(ProblemType.CONFLICT, "La composición está congelada: el desafío ya se publicó.");
		}
	}

	public boolean isFrozen() {
		return frozenAt != null;
	}

	public UUID id() {
		return id;
	}

	public UUID challengeId() {
		return challengeId;
	}

	public UUID cohortId() {
		return cohortId;
	}

	public boolean shuffleQuestions() {
		return shuffleQuestions;
	}

	public Instant frozenAt() {
		return frozenAt;
	}

	public Instant updatedAt() {
		return updatedAt;
	}
}
