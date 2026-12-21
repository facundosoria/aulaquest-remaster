package com.aulaquest.chat.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.aulaquest.chat.domain.Message;
import com.aulaquest.chat.domain.port.Messages;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface ChatMessageRepository extends Repository<Message, UUID>, Messages {

	@Override
	@Query("""
			SELECT new com.aulaquest.chat.domain.port.Messages$RoomUnread(m.roomId, COUNT(m))
			FROM ChatMessage m LEFT JOIN ChatReadState rs ON rs.roomId = m.roomId AND rs.accountId = :accountId
			WHERE m.roomId IN :roomIds AND m.authorId <> :accountId AND m.hidden = false
			  AND m.seq > COALESCE(rs.lastReadSeq, 0)
			GROUP BY m.roomId""")
	List<RoomUnread> unreadByRoom(@Param("roomIds") Collection<UUID> roomIds, @Param("accountId") UUID accountId);
}
