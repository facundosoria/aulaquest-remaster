package com.aulaquest.chat.infrastructure;

import java.util.UUID;

import com.aulaquest.chat.domain.Message;
import com.aulaquest.chat.domain.port.Messages;
import org.springframework.data.repository.Repository;

public interface ChatMessageRepository extends Repository<Message, UUID>, Messages {
}
