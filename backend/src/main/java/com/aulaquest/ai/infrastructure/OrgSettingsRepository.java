package com.aulaquest.ai.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.ai.domain.AiOrgSettings;
import com.aulaquest.ai.domain.port.OrgSettings;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface OrgSettingsRepository extends Repository<AiOrgSettings, UUID>, OrgSettings {

	@Override
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<AiOrgSettings> findForUpdateBy();
}
