package com.aulaquest.community.domain.port;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.community.domain.Comment;

/** Los comentarios de la organización del hilo. */
public interface Comments {

	Comment saveAndFlush(Comment comment);

	Optional<Comment> findById(UUID id);

	List<Comment> findByIdIn(Collection<UUID> ids);

	/** Los comentarios de la publicación misma (no de sus respuestas), sin borrar, los más viejos primero. */
	List<Comment> findByPostIdAndAnswerIdIsNullAndDeletedFalseOrderByCreatedAtAscIdAsc(UUID postId);

	/** Los comentarios de esas respuestas, sin borrar, los más viejos primero. */
	List<Comment> findByAnswerIdInAndDeletedFalseOrderByCreatedAtAscIdAsc(Collection<UUID> answerIds);
}
