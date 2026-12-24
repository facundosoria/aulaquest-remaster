package com.aulaquest.identity.domain;

import java.util.Arrays;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/** El rol de una cuenta dentro de su organización. Una cuenta tiene uno solo. */
public enum Role {
	ADMIN,
	GESTOR,
	PROFESSOR,
	STUDENT;

	/** El rol con ese nombre exacto; 400 si no es ninguno. */
	public static Role named(String name) {
		return Arrays.stream(values()).filter(role -> role.name().equals(name)).findFirst()
				.orElseThrow(() -> new ProblemException(ProblemType.VALIDATION_ERROR, "El rol no es válido."));
	}
}
