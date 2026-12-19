package com.aulaquest.administration.domain.port;

import java.util.List;
import java.util.Optional;

import com.aulaquest.administration.domain.ParameterValue;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;

/** Los valores propios de la organización del hilo. */
public interface ParameterValues {

	List<ParameterValue> findAll();

	Optional<ParameterValue> findByKey(String key);

	/**
	 * La fila bloqueada hasta el final de la transacción: dos cambios del mismo parámetro se hacen
	 * uno después del otro y sus versiones salen seguidas.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<ParameterValue> findForUpdateByKey(String key);

	/** Guarda ya, para que dos primeros cambios a la vez choquen acá y no al confirmar. */
	ParameterValue saveAndFlush(ParameterValue value);
}
