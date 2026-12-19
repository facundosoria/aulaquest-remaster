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
	/** Lo mismo que el anterior en cualquier cohorte de la organización. */
	public static final String COHORTS_MANAGE_ALL = "courses.cohorts.manage-all";
	/** Archivar cualquier cohorte de la organización. */
	public static final String COHORTS_ARCHIVE_ALL = "courses.cohorts.archive-all";
	public static final String ENROLLMENTS_READ = "courses.enrollments.read";
	public static final String ENROLLMENTS_WRITE = "courses.enrollments.write";
	/** Inscribirse y ver las propias. */
	public static final String ENROLLMENTS_SELF = "courses.enrollments.self";

	private CoursesPermissions() {
	}
}
