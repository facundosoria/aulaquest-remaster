package com.aulaquest.theoretical.domain;

import java.util.Optional;
import java.util.Set;

import com.aulaquest.courses.spi.StaffRole;

import static com.aulaquest.theoretical.domain.TheoreticalPermissions.ATTEMPTS_GRADE;
import static com.aulaquest.theoretical.domain.TheoreticalPermissions.ATTEMPTS_READ;
import static com.aulaquest.theoretical.domain.TheoreticalPermissions.COMPOSITIONS_READ;
import static com.aulaquest.theoretical.domain.TheoreticalPermissions.COMPOSITIONS_READ_ALL;
import static com.aulaquest.theoretical.domain.TheoreticalPermissions.COMPOSITIONS_WRITE;
import static com.aulaquest.theoretical.domain.TheoreticalPermissions.QUESTIONS_READ;
import static com.aulaquest.theoretical.domain.TheoreticalPermissions.QUESTIONS_WRITE;

/**
 * Qué puede hacer alguien del personal con lo teórico de una cohorte. Es la única regla de acceso de
 * {@code theoretical} para el personal: cada método exige el permiso de la acción <em>y</em> el alcance (un
 * papel en la cohorte, o el permiso sobre toda la organización). Lo del alumno (su intento) lo decide el
 * dueño del intento, que da {@code challenges}.
 *
 * <p>Como el viejo: el banco lo veía cualquier docente de la cohorte y lo cargaba el de escritura
 * ({@code th/services/CourseBankGuard.java:25-31}, {@code :125-145}); el administrador leía el contenido de
 * cualquiera pero no lo editaba ni tocaba el banco ({@code reg:1414-1427}, {@code :1488-1501};
 * {@code th/services/ContentAccessGuard.java:104}, {@code :155-158}).
 *
 * @param role su papel en la cohorte, si la da
 * @param permissions los de su sesión
 */
public record TheoreticalAccess(Optional<StaffRole> role, Set<String> permissions) {

	public TheoreticalAccess {
		permissions = Set.copyOf(permissions);
	}

	/** El banco y cada pregunta con su clave: cualquier papel, también solo lectura. */
	public boolean canReadBank() {
		return has(QUESTIONS_READ) && role.isPresent();
	}

	/** Cargar, editar y borrar preguntas: papel de gestor o docente. */
	public boolean canWriteBank() {
		return has(QUESTIONS_WRITE) && role.map(StaffRole::canWrite).orElse(false);
	}

	/** La composición de un desafío, con las claves: cualquier papel, o el administrador. */
	public boolean canReadComposition() {
		return (has(COMPOSITIONS_READ) && role.isPresent()) || has(COMPOSITIONS_READ_ALL);
	}

	/** Componer: papel de gestor o docente. */
	public boolean canCompose() {
		return has(COMPOSITIONS_WRITE) && role.map(StaffRole::canWrite).orElse(false);
	}

	/** Las respuestas de un intento con la clave: cualquier papel, o el administrador. */
	public boolean canReadAttempts() {
		return (has(ATTEMPTS_READ) && role.isPresent()) || has(COMPOSITIONS_READ_ALL);
	}

	/** Corregir las abiertas: papel de gestor o docente. Ni el de solo lectura ni el administrador. */
	public boolean canGrade() {
		return has(ATTEMPTS_GRADE) && role.map(StaffRole::canWrite).orElse(false);
	}

	private boolean has(String permission) {
		return permissions.contains(permission);
	}
}
