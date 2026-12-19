package com.aulaquest.testsupport;

import java.util.Locale;
import java.util.UUID;

import com.aulaquest.identity.domain.Role;

public record TestUser(UUID id, String email, String password) {

	static final String PASSWORD = "clave de prueba";

	/** El mismo email en todas las organizaciones de prueba: así cada login prueba también el aislamiento. */
	static String emailOf(Role role) {
		return role.name().toLowerCase(Locale.ROOT) + "@aulaquest.test";
	}
}
