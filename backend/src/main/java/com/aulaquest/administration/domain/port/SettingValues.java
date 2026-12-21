package com.aulaquest.administration.domain.port;

import java.util.List;
import java.util.Optional;

import com.aulaquest.administration.domain.SettingValue;

/** Los ajustes que cambió la organización del hilo. Para cambiarlos, bloqueados: {@link RowLocks}. */
public interface SettingValues {

	List<SettingValue> findAll();

	Optional<SettingValue> findByKey(String key);

	SettingValue saveAndFlush(SettingValue value);
}
