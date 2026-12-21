package com.aulaquest.community.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.community.domain.PostStatus;

/**
 * Lo que {@code community} devuelve de un hilo. {@code body} es el Markdown tal como lo escribió el autor (para
 * editarlo) y {@code bodyHtml} lo que se muestra: sale de {@code CommunityMarkdown}, el único punto que convierte, y
 * se calcula al leer. {@code hidden} solo llega en {@code true} a quien modera y a su autor, que son los únicos que
 * ven lo oculto.
 */
public final class ThreadDetails {

	private ThreadDetails() {
	}

	/** Quién escribió: el nombre sale de {@code identity}; si la cuenta ya no está, queda sin nombre. */
	public record AuthorDetails(UUID id, String firstNames, String lastNames) {
	}

	public record CommentDetails(UUID id, UUID postId, UUID answerId, AuthorDetails author, String body, String bodyHtml,
			boolean hidden, Instant createdAt, Instant updatedAt) {
	}

	/** Una fila del listado: el extracto es texto plano de hasta 200 caracteres. */
	public record PostSummaryDetails(UUID id, UUID forumId, String title, String excerpt, List<String> tags,
			AuthorDetails author, PostStatus status, int score, int answersCount, boolean accepted, boolean validated,
			boolean hidden, Instant createdAt, Instant lastActivityAt) {
	}

	/**
	 * Una publicación con sus comentarios.
	 *
	 * @param myVote el voto de quien mira: {@code 1}, {@code -1} o {@code 0}
	 */
	public record PostDetails(UUID id, UUID cohortId, UUID forumId, String title, String body, String bodyHtml,
			List<String> tags, AuthorDetails author, PostStatus status, boolean hidden, boolean validated,
			UUID acceptedAnswerId, int score, int myVote, int answersCount, int commentsCount, Instant createdAt,
			Instant updatedAt, Instant lastActivityAt, List<CommentDetails> comments) {
	}

	/** Una respuesta con sus comentarios. */
	public record AnswerDetails(UUID id, UUID postId, AuthorDetails author, String body, String bodyHtml, boolean hidden,
			boolean validated, boolean accepted, int score, int myVote, int commentsCount, Instant createdAt,
			Instant updatedAt, List<CommentDetails> comments) {
	}

	/** El puntaje que quedó y el voto de quien votó ({@code 0} si lo retiró). */
	public record VoteDetails(int score, int myVote) {
	}

	/** La respuesta aceptada que quedó, o {@code null} si se quitó. */
	public record AcceptDetails(UUID acceptedAnswerId) {
	}
}
