package com.aulaquest.administration.domain.port;

import java.util.List;
import java.util.Optional;

import com.aulaquest.administration.domain.ParameterDefinition;
import com.aulaquest.administration.domain.ParameterStatus;

/** El catálogo de parámetros. Es de la plataforma: no depende de la organización del hilo. */
public interface ParameterDefinitions {

	List<ParameterDefinition> findByStatusOrderByKeyAsc(ParameterStatus status);

	Optional<ParameterDefinition> findByKeyAndStatus(String key, ParameterStatus status);
}
