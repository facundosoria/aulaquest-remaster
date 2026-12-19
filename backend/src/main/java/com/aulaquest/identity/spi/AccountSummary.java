package com.aulaquest.identity.spi;

import java.util.UUID;

/**
 * Una cuenta vista desde otro módulo. Nunca lleva la clave ni nada de la sesión.
 *
 * @param role {@code ADMIN}, {@code GESTOR}, {@code PROFESSOR} o {@code STUDENT}
 * @param status {@code PENDING_EMAIL}, {@code PENDING_COURSE}, {@code ACTIVE}, {@code SUSPENDED} o
 *     {@code DEACTIVATED}
 */
public record AccountSummary(UUID id, String email, String firstNames, String lastNames, String role,
		String status) {

	public boolean isActive() {
		return "ACTIVE".equals(status);
	}

	public boolean isStudent() {
		return "STUDENT".equals(role);
	}
}
