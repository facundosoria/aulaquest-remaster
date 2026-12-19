package com.aulaquest.reporting.application;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Qué índice único chocó al guardar. Solo esa violación es "ya existe": cualquier otra sigue su camino
 * hasta el manejador de errores. Es la misma idea que {@code courses.application.UniqueKeys}, que no
 * se alcanza desde acá.
 */
final class UniqueKeys {

	private UniqueKeys() {
	}

	static boolean violated(DataIntegrityViolationException exception, String constraint) {
		for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
			if (cause instanceof ConstraintViolationException violation) {
				return constraint.equalsIgnoreCase(violation.getConstraintName());
			}
		}
		return false;
	}
}
