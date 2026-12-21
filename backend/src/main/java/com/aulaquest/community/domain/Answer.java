package com.aulaquest.community.domain;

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
 * Una respuesta a una publicación. El cuerpo es el Markdown como lo escribió el autor. Se oculta y se restaura
 * (409 si no cambia nada, como {@link Post}; {@code ContentHiddenStateService.java:244}), se borra con borrado lógico y puede tener el sello docente. Cuál es
 * la aceptada lo dice la publicación. El puntaje y los comentarios se cambian con la fila bloqueada.
 */
@Entity(name = "CommunityAnswer")
@Table(name = "community_answer")
public class Answer {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(name = "post_id", nullable = false, updatable = false)
	private UUID postId;

	@Column(name = "author_id", nullable = false, updatable = false)
	private UUID authorId;

	@Column(nullable = false, columnDefinition = "text")
	private String body;

	@Column(nullable = false)
	private boolean hidden;

	@Column(nullable = false)
	private boolean deleted;

	@Column(nullable = false)
	private boolean validated;

	@Column(nullable = false)
	private int score;

	@Column(name = "comments_count", nullable = false)
	private int commentsCount;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Answer() {
	}

	public Answer(UUID cohortId, UUID postId, UUID authorId, String body, Instant now) {
		this.cohortId = Objects.requireNonNull(cohortId);
		this.postId = Objects.requireNonNull(postId);
		this.authorId = Objects.requireNonNull(authorId);
		this.body = Objects.requireNonNull(body);
		this.createdAt = Objects.requireNonNull(now);
		this.updatedAt = now;
	}

	public void edit(String newBody, Instant now) {
		this.body = Objects.requireNonNull(newBody);
		this.updatedAt = Objects.requireNonNull(now);
	}

	public void delete(Instant now) {
		this.deleted = true;
		this.updatedAt = Objects.requireNonNull(now);
	}

	/** @throws ProblemException 409 si ya está oculta */
	public void hide(Instant now) {
		if (hidden) {
			throw new ProblemException(ProblemType.CONFLICT, "La respuesta ya está oculta.");
		}
		this.hidden = true;
		this.updatedAt = Objects.requireNonNull(now);
	}

	/** @throws ProblemException 409 si no está oculta */
	public void restore(Instant now) {
		if (!hidden) {
			throw new ProblemException(ProblemType.CONFLICT, "La respuesta no está oculta.");
		}
		this.hidden = false;
		this.updatedAt = Objects.requireNonNull(now);
	}

	/** El sello docente. Devuelve si cambió algo. */
	public boolean setValidated(boolean value) {
		if (validated == value) {
			return false;
		}
		this.validated = value;
		return true;
	}

	public void addScore(int delta) {
		this.score += delta;
	}

	public void commentAdded(int max) {
		if (commentsCount >= max) {
			throw new IllegalStateException("La respuesta ya tiene " + max + " comentarios");
		}
		this.commentsCount++;
	}

	public void commentRemoved() {
		this.commentsCount = Math.max(0, commentsCount - 1);
	}

	public boolean isOf(UUID cohort) {
		return cohortId.equals(cohort);
	}

	public UUID id() {
		return id;
	}

	public UUID cohortId() {
		return cohortId;
	}

	public UUID postId() {
		return postId;
	}

	public UUID authorId() {
		return authorId;
	}

	public String body() {
		return body;
	}

	public boolean hidden() {
		return hidden;
	}

	public boolean deleted() {
		return deleted;
	}

	public boolean validated() {
		return validated;
	}

	public int score() {
		return score;
	}

	public int commentsCount() {
		return commentsCount;
	}

	public Instant createdAt() {
		return createdAt;
	}

	public Instant updatedAt() {
		return updatedAt;
	}
}
