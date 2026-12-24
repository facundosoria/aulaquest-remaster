package com.aulaquest.identity.domain;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * Sobre qué cuentas actúa cada rol: suspender, reactivar, dar de baja y cambiar el rol (desde cuál y a cuál). Como la baja del sistema viejo, el gestor
 * solo llega a docentes y gestores. Lo que no está en la lista no se puede.
 */
public final class AccountManagementPolicy {

	private static final Map<Role, Set<Role>> MAY_MANAGE = Map.of(
			Role.ADMIN, EnumSet.allOf(Role.class),
			Role.GESTOR, EnumSet.of(Role.GESTOR, Role.PROFESSOR));

	private AccountManagementPolicy() {
	}

	public static boolean mayManage(Role actor, Role target) {
		return actor != null && target != null && MAY_MANAGE.getOrDefault(actor, Set.of()).contains(target);
	}

	public static void requireMayManage(Role actor, Role target) {
		if (!mayManage(actor, target)) {
			throw new ProblemException(ProblemType.FORBIDDEN, "Su rol no puede administrar una cuenta de ese rol.");
		}
	}

	/**
	 * Un gestor solo deshace la suspensión que puso un gestor. {@code suspender} es el rol que tiene hoy quien
	 * suspendió; sin saberlo ({@code null}), solo el administrador.
	 */
	public static void requireMayReactivate(Role actor, Role suspender) {
		if (actor != Role.ADMIN && suspender != Role.GESTOR) {
			throw new ProblemException(ProblemType.FORBIDDEN,
					"No la suspendió un gestor: solo un administrador la reactiva.");
		}
	}

	/**
	 * Volver a invitar a alguien dado de baja, con la misma regla que reactivar. {@code deactivator} es el rol que
	 * tiene hoy quien hizo la última baja; sin saberlo ({@code null}), solo el administrador. Decidido por el agente,
	 * a confirmar por el dueño ({@code docs/specs/courses-padron-e-invitaciones}, pregunta 6).
	 */
	public static void requireMayReinvite(Role actor, Role deactivator) {
		if (actor != Role.ADMIN && deactivator != Role.GESTOR) {
			throw new ProblemException(ProblemType.CONFLICT,
					"No la dio de baja un gestor: solo un administrador la vuelve a invitar.");
		}
	}
}
