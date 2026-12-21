package com.aulaquest.community.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;

/**
 * Un foro de la comunidad de una cohorte. Lo arma el personal; se edita, se ordena y se archiva, no se borra. En
 * uno archivado no se escribe: ni publicar, ni editar, ni responder, ni comentar, ni votar, ni aceptar, como el
 * viejo (en {@code services/community/src/main/java/ar/edu/utn/frc/tup/p4/community/posts/services/}:
 * {@code QuestionService.java:104}, {@code PostEditService.java:177} y {@code :231}, {@code AnswerService.java:156},
 * {@code :229} y {@code :330}, {@code CommentWriter.java:142}, {@code CommentEditService.java:169} y {@code :187},
 * {@code VoteService.java:219} y {@code :274}, {@code AnswerAcceptance.java:125}); lo que tiene se sigue viendo.
 * Los valores llegan revisados por {@code ContentLimits}.
 */
@Entity(name = "CommunityForum")
@Table(name = "community_forum")
public class Forum {

	/** Los foros de una cohorte, archivados incluidos: el tope es de la cantidad que se creó, y no se reusa un lugar. */
	public static final int MAX_PER_COHORT = 50;

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(nullable = false, updatable = false)
	private short slot;

	@Column(nullable = false, length = 150)
	private String title;

	@Column(length = 400)
	private String description;

	@Column(name = "display_order", nullable = false)
	private int displayOrder;

	@Column(nullable = false)
	private boolean archived;

	@Column(name = "created_by", nullable = false, updatable = false)
	private UUID createdBy;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Forum() {
	}

	/**
	 * @param slot su lugar entre los {@link #MAX_PER_COHORT} de la cohorte, de 0 a 49; también es su orden al nacer
	 */
	public Forum(UUID cohortId, int slot, String title, String description, UUID actor, Instant now) {
		if (slot < 0 || slot >= MAX_PER_COHORT) {
			throw new IllegalArgumentException("El lugar de un foro va de 0 a " + (MAX_PER_COHORT - 1));
		}
		this.cohortId = Objects.requireNonNull(cohortId);
		this.slot = (short) slot;
		this.title = Objects.requireNonNull(title);
		this.description = description;
		this.displayOrder = slot;
		this.archived = false;
		this.createdBy = Objects.requireNonNull(actor);
		this.createdAt = Objects.requireNonNull(now);
		this.updatedAt = now;
	}

	/** Cambia el título y la descripción, ya revisados. */
	public void edit(String newTitle, String newDescription, Instant now) {
		this.title = Objects.requireNonNull(newTitle);
		this.description = newDescription;
		this.updatedAt = Objects.requireNonNull(now);
	}

	/** Lo pone en ese lugar de la lista. */
	public void moveTo(int order, Instant now) {
		if (order < 0) {
			throw new IllegalArgumentException("El orden no es negativo");
		}
		this.displayOrder = order;
		this.updatedAt = Objects.requireNonNull(now);
	}

	/** Lo archiva. Archivar uno archivado no cambia nada. */
	public void archive(Instant now) {
		if (!archived) {
			this.archived = true;
			this.updatedAt = Objects.requireNonNull(now);
		}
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

	public int slot() {
		return slot;
	}

	public String title() {
		return title;
	}

	public String description() {
		return description;
	}

	public int displayOrder() {
		return displayOrder;
	}

	public boolean archived() {
		return archived;
	}

	public UUID createdBy() {
		return createdBy;
	}

	public Instant createdAt() {
		return createdAt;
	}

	public Instant updatedAt() {
		return updatedAt;
	}
}
