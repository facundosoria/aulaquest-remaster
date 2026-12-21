package com.aulaquest.administration.domain.port;

import java.util.List;
import java.util.Optional;

import com.aulaquest.administration.domain.ParameterValue;

/** Los valores propios de la organización del hilo. Para cambiarlos, bloqueados: {@link RowLocks}. */
public interface ParameterValues {

	List<ParameterValue> findAll();

	Optional<ParameterValue> findByKey(String key);

	/** Guarda ya, para que dos primeros cambios a la vez choquen acá y no al confirmar. */
	ParameterValue saveAndFlush(ParameterValue value);
}
