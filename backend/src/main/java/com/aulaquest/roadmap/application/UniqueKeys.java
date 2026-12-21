package com.aulaquest.roadmap.application;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Qué índice único chocó al guardar. Solo esa violación dice "otro llegó primero": cualquier otra (un valor demasiado
 * largo, un check) sigue su camino hasta el manejador de errores. Como {@code community.application.UniqueKeys}.
 */
final class UniqueKeys {

	private UniqueKeys() {
	}

	/** @return si la causa es la violación de la restricción o el índice con ese nombre */
	static boolean violated(DataIntegrityViolationException exception, String constraint) {
		for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
			if (cause instanceof ConstraintViolationException violation) {
				return constraint.equalsIgnoreCase(violation.getConstraintName());
			}
		}
		return false;
	}
}
