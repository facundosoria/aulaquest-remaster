package com.aulaquest.administration.domain.port;

import java.util.List;
import java.util.Optional;

import com.aulaquest.administration.domain.SettingValue;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;

/** Los ajustes que cambió la organización del hilo. */
public interface SettingValues {

	List<SettingValue> findAll();

	Optional<SettingValue> findByKey(String key);

	/** La fila bloqueada hasta el final de la transacción, como en {@link ParameterValues}. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<SettingValue> findForUpdateByKey(String key);

	SettingValue saveAndFlush(SettingValue value);
}
