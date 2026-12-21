package com.aulaquest.roadmap.domain;

import java.util.Optional;
import java.util.Set;

import com.aulaquest.courses.spi.StaffRole;

/**
 * Lo que puede hacer alguien en el camino de una cohorte, con sus permisos y su papel en ella ({@code spec.md},
 * "Quién puede qué"). Es el único punto que lo decide; {@code RoadmapAccess} le trae el papel de {@code courses}.
 *
 * @param permissions los permisos de la cuenta
 * @param staffRole su papel en la cohorte, si da la cohorte
 * @param student si la cursa (inscripción validada y sin retirar)
 */
public record RoadmapStanding(Set<String> permissions, Optional<StaffRole> staffRole, boolean student) {

	/** Ver el camino con sus reglas: cualquier papel en la cohorte; o administrador o gestor, en cualquiera. */
	public boolean canRead() {
		return permissions.contains(RoadmapPermissions.ROADMAPS_MANAGE_ALL)
				|| permissions.contains(RoadmapPermissions.ROADMAPS_READ) && staffRole.isPresent();
	}

	/** Crear, editar y borrar: papel de gestor o docente en la cohorte; o administrador o gestor, en cualquiera. */
	public boolean canWrite() {
		return permissions.contains(RoadmapPermissions.ROADMAPS_MANAGE_ALL)
				|| permissions.contains(RoadmapPermissions.ROADMAPS_WRITE) && staffRole.map(StaffRole::canWrite).orElse(false);
	}

	/** Ver su propio camino: el alumno validado. */
	public boolean canSeeOwnProgress() {
		return permissions.contains(RoadmapPermissions.PROGRESS_SELF) && student;
	}

	/** Ver el camino de un alumno: una cuenta docente con cualquier papel en la cohorte; o administrador, en cualquiera. */
	public boolean canSeeStudentProgress() {
		return permissions.contains(RoadmapPermissions.PROGRESS_READ_ALL)
				|| permissions.contains(RoadmapPermissions.PROGRESS_READ) && staffRole.isPresent();
	}
}
