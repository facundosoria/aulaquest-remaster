package com.aulaquest.administration.domain.port;

import com.aulaquest.administration.domain.ParameterChange;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** El historial de los parámetros de la organización del hilo. */
public interface ParameterChanges {

	ParameterChange saveAndFlush(ParameterChange change);

	Page<ParameterChange> findByKeyOrderByVersionDesc(String key, Pageable pageable);
}
