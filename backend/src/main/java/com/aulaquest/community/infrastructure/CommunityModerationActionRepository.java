package com.aulaquest.community.infrastructure;

import java.util.UUID;

import com.aulaquest.community.domain.ModerationAction;
import com.aulaquest.community.domain.port.ModerationActions;
import org.springframework.data.repository.Repository;

public interface CommunityModerationActionRepository extends Repository<ModerationAction, UUID>, ModerationActions {
}
