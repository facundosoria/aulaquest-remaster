package com.aulaquest.theoretical.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.theoretical.domain.rules.QuestionShapes;
import com.aulaquest.theoretical.domain.rules.QuestionType;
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
 * Una pregunta del banco de una cohorte. Lo que dice está en sus versiones: editar crea la siguiente y las
 * anteriores no cambian ({@code th/entities/ItemEntity.java:339-348}). Borrar es lógico
 * ({@code th-mig/V4__logical_delete_of_items.sql:8}): deja de verse en el banco y lo que ya la usa sigue
 * con su versión. El tipo no cambia.
 */
@Entity
@Table(name = "theoretical_question")
public class Question {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(name = "author_id", nullable = false, updatable = false)
	private UUID authorId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private QuestionType type;

	@Column(name = "current_version", nullable = false)
	private int currentVersion;

	@Column(name = "deleted_at")
	private Instant deletedAt;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Question() {
	}

	public Question(UUID cohortId, UUID authorId, QuestionType type, Instant now) {
		this.cohortId = Objects.requireNonNull(cohortId);
		this.authorId = Objects.requireNonNull(authorId);
		this.type = Objects.requireNonNull(type);
		// Nace con su versión 1 (la base no admite una pregunta sin versión): la arma firstVersion.
		this.currentVersion = 1;
		this.createdAt = Objects.requireNonNull(now);
		this.updatedAt = now;
	}

	/** La versión 1, la de la pregunta recién guardada. */
	public QuestionVersion firstVersion(QuestionShapes.Shaped shaped, UUID by, Instant now) {
		if (id == null || currentVersion != 1) {
			throw new IllegalStateException("La versión 1 es de la pregunta recién guardada");
		}
		return new QuestionVersion(id, 1, type, shaped, by, now);
	}

	/**
	 * La versión siguiente al editar, con lo que ya revisó {@link QuestionShapes}. La pregunta tiene
	 * que estar guardada (con id) y sin borrar.
	 */
	public QuestionVersion nextVersion(QuestionShapes.Shaped shaped, UUID by, Instant now) {
		if (id == null) {
			throw new IllegalStateException("La pregunta se guarda antes de su primera versión");
		}
		if (isDeleted()) {
			throw new IllegalStateException("Una pregunta borrada no se edita");
		}
		currentVersion++;
		updatedAt = now;
		return new QuestionVersion(id, currentVersion, type, shaped, by, now);
	}

	/** Deja de verse en el banco. Una sola vez. */
	public void delete(Instant now) {
		if (isDeleted()) {
			throw new IllegalStateException("La pregunta ya estaba borrada");
		}
		deletedAt = Objects.requireNonNull(now);
		updatedAt = now;
	}

	public boolean isDeleted() {
		return deletedAt != null;
	}

	public UUID id() {
		return id;
	}

	public UUID cohortId() {
		return cohortId;
	}

	public UUID authorId() {
		return authorId;
	}

	public QuestionType type() {
		return type;
	}

	public int currentVersion() {
		return currentVersion;
	}

	public Instant updatedAt() {
		return updatedAt;
	}
}
