package com.aulaquest.community.domain.port;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.aulaquest.community.domain.Answer;

/** Las respuestas de la organización del hilo. Lo compartido se cambia con la fila bloqueada ({@link RowLocks}). */
public interface Answers {

	Answer saveAndFlush(Answer answer);

	Optional<Answer> findById(UUID id);

	List<Answer> findByIdIn(Collection<UUID> ids);

	/**
	 * Las respuestas a la vista de una publicación, de a páginas: la aceptada primero y después por puntaje; las
	 * borradas no, y las ocultas solo para quien las ve ({@code seesHidden} o su autor).
	 *
	 * @param acceptedId la aceptada, o {@link #NONE}
	 */
	Page<Answer> findThread(UUID postId, boolean seesHidden, UUID viewerId, UUID acceptedId, Pageable pageable);

	/** Para {@code acceptedId} cuando no hay aceptada. */
	UUID NONE = new UUID(0L, 0L);
}
