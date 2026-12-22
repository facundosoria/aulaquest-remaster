package com.aulaquest.grader.config;

import java.util.regex.Pattern;

/**
 * La credencial del worker. No es un record a propósito: el valor sale solo como encabezado {@code Authorization} y
 * {@link #toString()} no lo dice. La forma es la que acepta el monolito
 * ({@code backend/.../grading/application/WorkerSettings.java}).
 */
public final class WorkerToken {

	static final int MIN_LENGTH = 32;
	static final int MAX_LENGTH = 512;
	private static final Pattern BEARER = Pattern.compile("[A-Za-z0-9._~+/-]+=*");

	private final String value;

	private WorkerToken(String value) {
		this.value = value;
	}

	static WorkerToken of(String value) throws ConfigException {
		if (value.length() < MIN_LENGTH || value.length() > MAX_LENGTH || !BEARER.matcher(value).matches()) {
			throw new ConfigException("La credencial tiene que tener de " + MIN_LENGTH + " a " + MAX_LENGTH
					+ " caracteres de un token Bearer (letras, dígitos, -._~+/ y = al final).");
		}
		return new WorkerToken(value);
	}

	public String authorization() {
		return "Bearer " + value;
	}

	@Override
	public String toString() {
		return "WorkerToken[oculta]";
	}
}
