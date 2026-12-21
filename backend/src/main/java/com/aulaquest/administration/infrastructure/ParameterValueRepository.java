package com.aulaquest.administration.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.administration.domain.ParameterValue;
import com.aulaquest.administration.domain.port.ParameterValues;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface ParameterValueRepository extends Repository<ParameterValue, UUID>, ParameterValues {

	/** Para {@code AdministrationRowLocking}, que después relee la fila. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<ParameterValue> findForUpdateByKey(String key);
}
