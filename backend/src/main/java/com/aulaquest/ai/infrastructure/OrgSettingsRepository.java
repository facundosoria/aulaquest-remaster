package com.aulaquest.ai.infrastructure;

import java.util.UUID;

import com.aulaquest.ai.domain.AiOrgSettings;
import com.aulaquest.ai.domain.port.OrgSettings;
import org.springframework.data.repository.Repository;

public interface OrgSettingsRepository extends Repository<AiOrgSettings, UUID>, OrgSettings {
}
