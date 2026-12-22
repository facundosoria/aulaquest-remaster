package com.aulaquest.grader.config;

/** La configuración no vale. El mensaje nombra la clave y nunca el valor, que puede ser un secreto. */
public final class ConfigException extends Exception {

	private static final long serialVersionUID = 1L;

	ConfigException(String message) {
		super(message);
	}
}
