package com.aulaquest.practical.application;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

/** Qué restricción única chocó al guardar. Como {@code market.application.UniqueKeys}. */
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
