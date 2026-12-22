package com.aulaquest.ai.infrastructure;

import java.util.UUID;

import com.aulaquest.ai.domain.TutorMessage;
import com.aulaquest.ai.domain.port.TutorMessages;
import org.springframework.data.repository.Repository;

public interface TutorMessageRepository extends Repository<TutorMessage, UUID>, TutorMessages {
}
