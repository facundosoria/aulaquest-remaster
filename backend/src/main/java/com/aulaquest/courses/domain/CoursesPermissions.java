package com.aulaquest.courses.domain;

/**
 * Los permisos de este módulo. Qué rol trae cada uno lo dice {@code CoursesPermissionGrants}. Varios
 * dicen solo qué acción se puede intentar: en qué cohorte, lo dice el papel ({@link CohortAccess}).
 */
public final class CoursesPermissions {

	public static final String COURSE_BASES_READ = "courses.course-bases.read";
	public static final String COURSE_BASES_WRITE = "courses.course-bases.write";
	/** Ver cohortes: las propias. */
	public static final String COHORTS_READ = "courses.cohorts.read";
	/** Ver todas las cohortes de la organización, sin papel en ellas. */
	public static final String COHORTS_READ_ALL = "courses.cohorts.read-all";
	public static final String COHORTS_CREATE = "courses.cohorts.create";
	/** Editar, activar, dar de baja, docentes y código: donde tenga papel de gestor o docente. */
	public static final String COHORTS_WRITE = "courses.cohorts.write";
	/** Activar, dar de baja y manejar los docentes de cualquier cohorte de la organización. */
	public static final String COHORTS_MANAGE_ALL = "courses.cohorts.manage-all";
	/**
	 * Editar, cambiar el código y resolver inscripciones (aprobar, rechazar, retirar, condición final)
	 * en cualquier cohorte de la organización, también donde tiene papel de solo lectura.
	 */
	public static final String COHORTS_WRITE_ALL = "courses.cohorts.write-all";
	/** Archivar cualquier cohorte de la organización. */
	public static final String COHORTS_ARCHIVE_ALL = "courses.cohorts.archive-all";
	public static final String ENROLLMENTS_READ = "courses.enrollments.read";
	public static final String ENROLLMENTS_WRITE = "courses.enrollments.write";
	/** Cargar la lista (padrón) de una cohorte: además, donde pueda resolver inscripciones. */
	public static final String ROSTER_WRITE = "courses.roster.write";
	/** Inscribirse y ver las propias. */
	public static final String ENROLLMENTS_SELF = "courses.enrollments.self";

	/** Leer el material: quien da la cohorte, quien la cursa y quien ve todas. */
	public static final String CONTENTS_READ = "courses.contents.read";
	/** Cambiar el material: donde pueda editar la cohorte. */
	public static final String CONTENTS_WRITE = "courses.contents.write";

	private CoursesPermissions() {
	}
}
