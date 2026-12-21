package com.aulaquest.administration.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.administration.domain.SettingValue;
import com.aulaquest.administration.domain.port.SettingValues;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface SettingValueRepository extends Repository<SettingValue, UUID>, SettingValues {

	/** Para {@code AdministrationRowLocking}, que después relee la fila. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<SettingValue> findForUpdateByKey(String key);
}
