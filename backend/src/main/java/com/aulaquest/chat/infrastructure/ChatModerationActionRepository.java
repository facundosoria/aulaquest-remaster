package com.aulaquest.chat.infrastructure;

import java.util.UUID;

import com.aulaquest.chat.domain.ModerationAction;
import com.aulaquest.chat.domain.port.ModerationActions;
import org.springframework.data.repository.Repository;

public interface ChatModerationActionRepository extends Repository<ModerationAction, UUID>, ModerationActions {
}
