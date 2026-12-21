package com.aulaquest.chat.domain.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.chat.domain.Message;
import org.springframework.data.domain.Limit;

/**
 * Los mensajes de la organización del hilo. Los de una sala se piden por su número ({@code (room_id, seq)} es
 * único y tiene índice) en los dos sentidos.
 */
public interface Messages {

	/** Guarda ya: un número o un id propio repetido choca en este momento y no al confirmar. */
	Message saveAndFlush(Message message);

	Optional<Message> findById(UUID id);

	/** El mensaje que esa cuenta ya mandó con ese id propio en la sala. */
	Optional<Message> findByRoomIdAndAuthorIdAndClientMessageId(UUID roomId, UUID authorId, String clientMessageId);

	/** Los últimos de la sala, el más nuevo primero. */
	List<Message> findByRoomIdOrderBySeqDesc(UUID roomId, Limit limit);

	/** Los que siguen al número dado, el más viejo primero. */
	List<Message> findByRoomIdAndSeqGreaterThanOrderBySeqAsc(UUID roomId, long seq, Limit limit);

	/** Los que preceden al número dado, el más nuevo primero. */
	List<Message> findByRoomIdAndSeqLessThanOrderBySeqDesc(UUID roomId, long seq, Limit limit);

	/** Los mensajes de la cuenta después de esa hora, el más nuevo primero: lo que cuenta el tope de envío. */
	List<Message> findByAuthorIdAndSentAtAfterOrderBySentAtDesc(UUID authorId, Instant after, Limit limit);
}
