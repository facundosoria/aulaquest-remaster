package com.aulaquest.identity.domain;

import java.util.Set;

public enum AccountStatus {
	/** Todavía no confirmó su email. */
	PENDING_EMAIL,
	/** Alumno con el email confirmado que todavía no está en ningún curso. */
	PENDING_COURSE,
	ACTIVE,
	SUSPENDED,
	/** Final: la cuenta no vuelve y su email queda libre. */
	DEACTIVATED;

	public boolean canBecome(AccountStatus next) {
		return switch (this) {
			case PENDING_EMAIL -> Set.of(ACTIVE, PENDING_COURSE, DEACTIVATED).contains(next);
			case PENDING_COURSE -> Set.of(ACTIVE, DEACTIVATED).contains(next);
			case ACTIVE -> Set.of(SUSPENDED, DEACTIVATED).contains(next);
			case SUSPENDED -> Set.of(ACTIVE, DEACTIVATED).contains(next);
			case DEACTIVATED -> false;
		};
	}

	/** Un alumno sin curso entra igual: es desde adentro que se suma a uno. */
	public boolean canSignIn() {
		return this == ACTIVE || this == PENDING_COURSE;
	}
}
