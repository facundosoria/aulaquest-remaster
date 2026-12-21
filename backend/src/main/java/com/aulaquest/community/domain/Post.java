package com.aulaquest.community.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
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
 * Una publicación (pregunta) de un foro. El cuerpo es el Markdown como lo escribió el autor. El estado es abierta,
 * cerrada o bloqueada, con las transiciones del viejo
 * ({@code services/community/src/main/java/ar/edu/utn/frc/tup/p4/community/moderation/services/PostStatusStateService.java:137-155}):
 * cerrar pide una abierta, reabrir una cerrada, bloquear una abierta o cerrada y desbloquear una bloqueada,
 * que vuelve al estado que tenía antes del bloqueo. Oculta, borrada y validada son banderas aparte (no hay un
 * estado oculto: cerrar y ocultar a la vez no se pisan). Ocultar lo ya oculto o restaurar lo visible es 409,
 * como el viejo ({@code ContentHiddenStateService.java:215}, {@code :244} y {@code :273}), nunca una operación que no hace nada. Los
 * contadores y la respuesta aceptada se cambian con la fila bloqueada ({@code RowLocks}).
 */
@Entity(name = "CommunityPost")
@Table(name = "community_post")
public class Post {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(name = "forum_id", nullable = false, updatable = false)
	private UUID forumId;

	@Column(name = "author_id", nullable = false, updatable = false)
	private UUID authorId;

	@Column(nullable = false, length = 255)
	private String title;

	@Column(nullable = false, columnDefinition = "text")
	private String body;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private PostStatus status;

	@Enumerated(EnumType.STRING)
	@Column(name = "status_before_lock", length = 10)
	private PostStatus statusBeforeLock;

	@Column(nullable = false)
	private boolean hidden;

	@Column(nullable = false)
	private boolean deleted;

	@Column(nullable = false)
	private boolean validated;

	@Column(name = "accepted_answer_id")
	private UUID acceptedAnswerId;

	@Column(nullable = false)
	private int score;

	@Column(name = "answers_count", nullable = false)
	private int answersCount;

	@Column(name = "comments_count", nullable = false)
	private int commentsCount;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Column(name = "last_activity_at", nullable = false)
	private Instant lastActivityAt;

	protected Post() {
	}

	/** Una publicación nueva: abierta, sin votos ni respuestas. Título y cuerpo llegan revisados. */
	public Post(UUID cohortId, UUID forumId, UUID authorId, String title, String body, Instant now) {
		this.cohortId = Objects.requireNonNull(cohortId);
		this.forumId = Objects.requireNonNull(forumId);
		this.authorId = Objects.requireNonNull(authorId);
		this.title = Objects.requireNonNull(title);
		this.body = Objects.requireNonNull(body);
		this.status = PostStatus.OPEN;
		this.createdAt = Objects.requireNonNull(now);
		this.updatedAt = now;
		this.lastActivityAt = now;
	}

	/** El autor cambia título y cuerpo. Una publicación bloqueada no se edita: el que llama ya lo revisó con {@link #authorCanEdit}. */
	public void edit(String newTitle, String newBody, Instant now) {
		this.title = Objects.requireNonNull(newTitle);
		this.body = Objects.requireNonNull(newBody);
		this.updatedAt = Objects.requireNonNull(now);
	}

	/** Borrado lógico: deja de verse para todos. */
	public void delete(Instant now) {
		this.deleted = true;
		this.updatedAt = Objects.requireNonNull(now);
	}

	/** Cerrada: no recibe respuestas. @throws ProblemException 409 si no está abierta */
	public void close(Instant now) {
		require(status == PostStatus.OPEN, "Solo se cierra una publicación abierta.");
		this.status = PostStatus.CLOSED;
		this.updatedAt = Objects.requireNonNull(now);
	}

	/** @throws ProblemException 409 si no está cerrada */
	public void reopen(Instant now) {
		require(status == PostStatus.CLOSED, "Solo se reabre una publicación cerrada.");
		this.status = PostStatus.OPEN;
		this.updatedAt = Objects.requireNonNull(now);
	}

	/** Bloqueada: ni respuestas, ni comentarios, ni votos. Recuerda el estado de antes. @throws ProblemException 409 si ya lo está */
	public void lock(Instant now) {
		require(status != PostStatus.LOCKED, "Solo se bloquea una publicación abierta o cerrada.");
		this.statusBeforeLock = status;
		this.status = PostStatus.LOCKED;
		this.updatedAt = Objects.requireNonNull(now);
	}

	/** Vuelve al estado que tenía antes del bloqueo. @throws ProblemException 409 si no está bloqueada */
	public void unlock(Instant now) {
		require(status == PostStatus.LOCKED, "Solo se desbloquea una publicación bloqueada.");
		this.status = statusBeforeLock == null ? PostStatus.OPEN : statusBeforeLock;
		this.statusBeforeLock = null;
		this.updatedAt = Objects.requireNonNull(now);
	}

	/** @throws ProblemException 409 si ya está oculta */
	public void hide(Instant now) {
		require(!hidden, "La publicación ya está oculta.");
		this.hidden = true;
		this.updatedAt = Objects.requireNonNull(now);
	}

	/** @throws ProblemException 409 si no está oculta */
	public void restore(Instant now) {
		require(hidden, "La publicación no está oculta.");
		this.hidden = false;
		this.updatedAt = Objects.requireNonNull(now);
	}

	/** El sello docente. Devuelve si cambió algo: dar el sello a una publicación que ya lo tiene no hace nada. */
	public boolean setValidated(boolean value) {
		if (validated == value) {
			return false;
		}
		this.validated = value;
		return true;
	}

	/**
	 * Acepta esa respuesta; si ya era la aceptada, la quita; si había otra, la reemplaza. Quien llama revisó que no sea
	 * una respuesta propia, que esté a la vista y que sea de esta publicación.
	 *
	 * @return la aceptada que queda, o {@code null} si se quitó
	 */
	public UUID toggleAccepted(UUID answerId) {
		Objects.requireNonNull(answerId);
		this.acceptedAnswerId = answerId.equals(acceptedAnswerId) ? null : answerId;
		return acceptedAnswerId;
	}

	/** Suma (o resta) al puntaje, con la fila bloqueada. */
	public void addScore(int delta) {
		this.score += delta;
	}

	/** Hubo movimiento en el hilo: sube en el listado de lo último. */
	public void touch(Instant now) {
		if (now.isAfter(lastActivityAt)) {
			this.lastActivityAt = now;
		}
	}

	public void answerAdded() {
		this.answersCount++;
	}

	public void answerRemoved() {
		this.answersCount = Math.max(0, answersCount - 1);
	}

	/** Se borró una respuesta: deja de contar y, si era la aceptada, la publicación vuelve a no tener aceptada. */
	public void answerDeleted(UUID answerId) {
		answerRemoved();
		if (answerId.equals(acceptedAnswerId)) {
			this.acceptedAnswerId = null;
		}
	}

	/** Un comentario más. @throws IllegalStateException si ya tiene el tope: quien llama lo revisó */
	public void commentAdded(int max) {
		if (commentsCount >= max) {
			throw new IllegalStateException("La publicación ya tiene " + max + " comentarios");
		}
		this.commentsCount++;
	}

	public void commentRemoved() {
		this.commentsCount = Math.max(0, commentsCount - 1);
	}

	public boolean acceptsAnswers() {
		return status == PostStatus.OPEN;
	}

	public boolean acceptsCommentsAndVotes() {
		return status != PostStatus.LOCKED;
	}

	public boolean authorCanEdit() {
		return status != PostStatus.LOCKED;
	}

	public boolean isOf(UUID cohort) {
		return cohortId.equals(cohort);
	}

	private static void require(boolean condition, String detail) {
		if (!condition) {
			throw new ProblemException(ProblemType.CONFLICT, detail);
		}
	}

	public UUID id() {
		return id;
	}

	public UUID cohortId() {
		return cohortId;
	}

	public UUID forumId() {
		return forumId;
	}

	public UUID authorId() {
		return authorId;
	}

	public String title() {
		return title;
	}

	public String body() {
		return body;
	}

	public PostStatus status() {
		return status;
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

	public UUID acceptedAnswerId() {
		return acceptedAnswerId;
	}

	public int score() {
		return score;
	}

	public int answersCount() {
		return answersCount;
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

	public Instant lastActivityAt() {
		return lastActivityAt;
	}
}
