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
 * Un comentario de una publicación o de una respuesta ({@code answerId} nulo es de la publicación). No hay
 * comentarios de comentarios. Markdown de hasta 1.000 caracteres, como lo escribió el autor.
 */
@Entity(name = "CommunityComment")
@Table(name = "community_comment")
public class Comment {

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

	@Column(name = "answer_id", updatable = false)
	private UUID answerId;

	@Column(name = "author_id", nullable = false, updatable = false)
	private UUID authorId;

	@Column(nullable = false, length = 1000)
	private String body;

	@Column(nullable = false)
	private boolean hidden;

	@Column(nullable = false)
	private boolean deleted;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Comment() {
	}

	/** @param answerId {@code null}: es un comentario de la publicación */
	public Comment(UUID cohortId, UUID postId, UUID answerId, UUID authorId, String body, Instant now) {
		this.cohortId = Objects.requireNonNull(cohortId);
		this.postId = Objects.requireNonNull(postId);
		this.answerId = answerId;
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

	/** @throws ProblemException 409 si ya está oculto */
	public void hide(Instant now) {
		if (hidden) {
			throw new ProblemException(ProblemType.CONFLICT, "El comentario ya está oculto.");
		}
		this.hidden = true;
		this.updatedAt = Objects.requireNonNull(now);
	}

	/** @throws ProblemException 409 si no está oculto */
	public void restore(Instant now) {
		if (!hidden) {
			throw new ProblemException(ProblemType.CONFLICT, "El comentario no está oculto.");
		}
		this.hidden = false;
		this.updatedAt = Objects.requireNonNull(now);
	}

	public boolean isOf(UUID cohort) {
		return cohortId.equals(cohort);
	}

	public boolean isOnAnswer() {
		return answerId != null;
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

	public UUID answerId() {
		return answerId;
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

	public Instant createdAt() {
		return createdAt;
	}

	public Instant updatedAt() {
		return updatedAt;
	}
}
