package com.aulaquest.identity.domain;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** Qué clave se acepta. Sin reglas de mayúsculas ni símbolos: larga y que no sea de las comunes. */
public final class PasswordPolicy {

	public static final int MIN_LENGTH = 12;
	/** BCrypt ignora lo que pasa de 72 bytes: dos claves distintas valdrían como la misma. */
	public static final int MAX_BYTES = 72;

	private static final Set<String> COMMON = loadCommon();

	private PasswordPolicy() {
	}

	/** El motivo por el que la clave no se acepta, escrito para el usuario; vacío si se acepta. */
	public static Optional<String> problemWith(String password) {
		if (password == null || password.length() < MIN_LENGTH) {
			return Optional.of("La contraseña lleva al menos " + MIN_LENGTH + " caracteres.");
		}
		if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
			return Optional.of("La contraseña es demasiado larga.");
		}
		if (COMMON.contains(password.toLowerCase(Locale.ROOT))) {
			return Optional.of("Esa contraseña es de las más usadas. Elegí otra.");
		}
		return Optional.empty();
	}

	private static Set<String> loadCommon() {
		try (InputStream in = PasswordPolicy.class.getResourceAsStream("/identity/common-passwords.txt");
				BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
			return reader.lines().map(String::strip).filter(line -> !line.isEmpty())
					.map(line -> line.toLowerCase(Locale.ROOT)).collect(Collectors.toUnmodifiableSet());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
