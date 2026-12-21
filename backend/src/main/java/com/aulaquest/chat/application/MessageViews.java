package com.aulaquest.chat.application;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.aulaquest.chat.domain.Message;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.stereotype.Component;

/**
 * El único punto que decide qué ve cada uno de un mensaje: un mensaje oculto lo ven entero sus moderadores y su autor;
 * para cualquier otro llega sin texto ({@code body} nulo). Lo usan la lista de mensajes, el envío y la moderación.
 */
@Component
class MessageViews {

	private final ChatNames names;

	MessageViews(ChatNames names) {
		this.names = names;
	}

	/** Los mensajes como los ve {@code user}; {@code moderator} es si modera la sala de esos mensajes. */
	List<MessageDetails> of(List<Message> found, AuthenticatedUser user, boolean moderator) {
		Set<UUID> authors = found.stream().map(Message::authorId).collect(Collectors.toSet());
		return of(found, user, moderator, names.of(authors));
	}

	/** Como {@link #of(List, AuthenticatedUser, boolean)}, con los nombres ya buscados. */
	List<MessageDetails> of(List<Message> found, AuthenticatedUser user, boolean moderator, ChatNames.Lookup people) {
		return found.stream().map(m -> new MessageDetails(m.id(), m.seq(), people.person(m.authorId()),
				m.hidden() && !moderator && !m.isBy(user.accountId()) ? null : m.body(), m.hidden(), m.sentAt())).toList();
	}
}
