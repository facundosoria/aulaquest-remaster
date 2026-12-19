package com.aulaquest.administration.domain.port;

import java.util.List;
import java.util.Optional;

import com.aulaquest.administration.domain.SettingDefinition;

/** Los ajustes que existen. Es de la plataforma: no depende de la organización del hilo. */
public interface SettingDefinitions {

	List<SettingDefinition> findAllByOrderByKeyAsc();

	Optional<SettingDefinition> findByKey(String key);
}
