package com.aulaquest.courses.domain;

import java.util.Optional;
import java.util.Set;

import com.aulaquest.courses.spi.StaffRole;

import static com.aulaquest.courses.domain.CoursesPermissions.COHORTS_ARCHIVE_ALL;
import static com.aulaquest.courses.domain.CoursesPermissions.CONTENTS_READ;
import static com.aulaquest.courses.domain.CoursesPermissions.CONTENTS_WRITE;
import static com.aulaquest.courses.domain.CoursesPermissions.COHORTS_MANAGE_ALL;
import static com.aulaquest.courses.domain.CoursesPermissions.COHORTS_READ;
import static com.aulaquest.courses.domain.CoursesPermissions.COHORTS_READ_ALL;
import static com.aulaquest.courses.domain.CoursesPermissions.COHORTS_WRITE;
import static com.aulaquest.courses.domain.CoursesPermissions.COHORTS_WRITE_ALL;
import static com.aulaquest.courses.domain.CoursesPermissions.ENROLLMENTS_READ;
import static com.aulaquest.courses.domain.CoursesPermissions.ENROLLMENTS_WRITE;
import static com.aulaquest.courses.domain.CoursesPermissions.ROSTER_WRITE;

/**
 * Qué puede hacer alguien en una cohorte. El permiso (de su rol en la organización) dice qué acción
 * puede intentar; el papel (su asignación en esta cohorte) dice si acá sí. Es la única regla de
 * acceso a una cohorte: todos los servicios preguntan acá.
 *
 * <p>Cada método exige el permiso de la acción <em>y</em> el alcance: un papel en la cohorte o el
 * permiso de alcance sobre toda la organización. Nada se concede por no estar prohibido.
 *
 * <p>Para el administrador y el gestor sin papel hace lo mismo que el sistema viejo
 * ({@code CohortMembershipResolver.getMembership}, {@code canWrite}): el administrador edita, cambia
 * el código y resuelve inscripciones en cualquiera; el gestor activa, da de baja y maneja docentes en
 * cualquiera, pero editar, el código y las inscripciones le piden papel de gestor o docente.
 *
 * @param role su papel en la cohorte, si la da
 * @param validatedStudent si la cursa: inscripción validada y sin retirar
 * @param permissions los de su sesión
 */
public record CohortAccess(Optional<StaffRole> role, boolean validatedStudent, Set<String> permissions) {

	/** Lo que vuelve en {@code myRole} para quien cursa la cohorte. */
	public static final String STUDENT = "STUDENT";

	public CohortAccess {
		permissions = Set.copyOf(permissions);
	}

	/** Quien tiene papel en ella, quien la cursa, o quien ve todas. */
	public boolean canView() {
		return has(COHORTS_READ) && (role.isPresent() || validatedStudent || has(COHORTS_READ_ALL));
	}

	/** Editar sus datos y cambiar el código: papel con escritura, o el administrador en cualquiera. */
	public boolean canEdit() {
		return has(COHORTS_WRITE) && (writesHere() || has(COHORTS_WRITE_ALL));
	}

	/** Activar, dar de baja y manejar docentes: papel con escritura, o gestor y administrador en cualquiera. */
	public boolean canManage() {
		return has(COHORTS_WRITE) && (writesHere() || has(COHORTS_MANAGE_ALL));
	}

	/** La lista de docentes: quien ve la cohorte, o quien maneja sus docentes. */
	public boolean canSeeProfessors() {
		return canView() || canManage();
	}

	public boolean canArchive() {
		return has(COHORTS_WRITE) && (writesHere() || has(COHORTS_ARCHIVE_ALL));
	}

	/** El docente de solo lectura también; el administrador, en cualquiera. */
	public boolean canReadEnrollments() {
		return has(ENROLLMENTS_READ) && (role.isPresent() || has(COHORTS_READ_ALL));
	}

	/** Aprobar, rechazar, retirar y cargar la condición final: gestor o docente de la cohorte, o el administrador. */
	public boolean canWriteEnrollments() {
		return has(ENROLLMENTS_WRITE) && (writesHere() || has(COHORTS_WRITE_ALL));
	}

	/** Cargar la lista: quien resuelve las inscripciones, porque la lista las valida. */
	public boolean canWriteRoster() {
		return has(ROSTER_WRITE) && canWriteEnrollments();
	}

	/** El material: quien da la cohorte, quien la cursa o quien ve todas. */
	public boolean canReadContents() {
		return has(CONTENTS_READ) && (role.isPresent() || validatedStudent || has(COHORTS_READ_ALL));
	}

	/** Las secciones ocultas son del personal. */
	public boolean seesHiddenContents() {
		return role.isPresent() || has(COHORTS_READ_ALL);
	}

	/** Como editar la cohorte: papel con escritura, o el administrador en cualquiera. */
	public boolean canWriteContents() {
		return has(CONTENTS_WRITE) && (writesHere() || has(COHORTS_WRITE_ALL));
	}

	/** El código es para el personal: quien da la cohorte o quien puede ver o manejar todas. */
	public boolean seesInvitationCode() {
		return role.isPresent() || has(COHORTS_READ_ALL) || canManage();
	}

	/** {@code GESTOR}, {@code PROFESSOR}, {@code PROFESSOR_READ_ONLY}, {@code STUDENT} o {@code null}. */
	public String myRole() {
		return role.map(Enum::name).orElse(validatedStudent ? STUDENT : null);
	}

	/** Quien crea una cohorte queda en ella: como gestor si puede manejar todas, si no como docente. */
	public static StaffRole creatorRole(Set<String> permissions) {
		return permissions.contains(COHORTS_MANAGE_ALL) ? StaffRole.GESTOR : StaffRole.PROFESSOR;
	}

	private boolean writesHere() {
		return role.map(StaffRole::canWrite).orElse(false);
	}

	private boolean has(String permission) {
		return permissions.contains(permission);
	}
}
