package com.aulaquest.economy.domain;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.aulaquest.courses.spi.StaffRole;

import static com.aulaquest.economy.domain.EconomyPermissions.ACCOUNTS_READ;
import static com.aulaquest.economy.domain.EconomyPermissions.ACCOUNTS_READ_ALL;
import static com.aulaquest.economy.domain.EconomyPermissions.ACCOUNTS_SELF;
import static com.aulaquest.economy.domain.EconomyPermissions.GRANTS_WRITE;
import static com.aulaquest.economy.domain.EconomyPermissions.GRANTS_WRITE_ALL;

/**
 * Qué puede hacer alguien con las cuentas de una cohorte. Es la única regla de acceso de
 * {@code economy}: los endpoints preguntan acá. Cada método exige el permiso de la acción
 * <em>y</em> el alcance: un papel en la cohorte o el permiso sobre toda la organización.
 *
 * <p>Como el viejo: el personal ve una cuenta si es administrador o si da la cohorte, con cualquier
 * papel ({@code acc/services/impl/accounts/AccountAuthorizationServiceImpl.java:117-125}); el ajuste
 * lo hacen el administrador en cualquier cohorte y el docente con escritura en la cohorte
 * ({@code :94-101}); anula el autor, o el administrador cualquiera
 * ({@code acc/services/impl/coins/CoinGrantVoider.java:94-96}).
 *
 * @param role su papel en la cohorte, si la da
 * @param permissions los de su sesión
 */
public record EconomyAccess(Optional<StaffRole> role, Set<String> permissions) {

	public EconomyAccess {
		permissions = Set.copyOf(permissions);
	}

	/** La cuenta propia: solo quien tiene el rol de alumno, sin mirar papeles. */
	public static boolean canSeeOwn(Set<String> permissions) {
		return permissions.contains(ACCOUNTS_SELF);
	}

	/** Las cuentas de la cohorte, con saldo y vidas: cualquier papel, también solo lectura, o el administrador. */
	public boolean canSeeAccounts() {
		return has(ACCOUNTS_READ) && (role.isPresent() || has(ACCOUNTS_READ_ALL));
	}

	/** Los movimientos y el inventario de un alumno: solo el administrador. */
	public boolean canSeeStudentDetail() {
		return has(ACCOUNTS_READ_ALL);
	}

	/** Dar o quitar monedas y ver los conceptos: papel con escritura, o el administrador en cualquiera. */
	public boolean canGrant() {
		return has(GRANTS_WRITE) && (role.map(StaffRole::canWrite).orElse(false) || has(GRANTS_WRITE_ALL));
	}

	/** Anular un ajuste: quien puede ajustar, si es el autor; el administrador, cualquiera. */
	public boolean canVoid(UUID author, UUID me) {
		return canGrant() && (has(GRANTS_WRITE_ALL) || me.equals(author));
	}

	private boolean has(String permission) {
		return permissions.contains(permission);
	}
}
