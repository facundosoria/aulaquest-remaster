package com.aulaquest.courses.infrastructure;

import java.util.HashSet;
import java.util.Set;

import com.aulaquest.platform.spi.security.PermissionGrants;
import org.springframework.stereotype.Component;

import static com.aulaquest.courses.domain.CoursesPermissions.COHORTS_ARCHIVE_ALL;
import static com.aulaquest.courses.domain.CoursesPermissions.COHORTS_CREATE;
import static com.aulaquest.courses.domain.CoursesPermissions.CONTENTS_READ;
import static com.aulaquest.courses.domain.CoursesPermissions.CONTENTS_WRITE;
import static com.aulaquest.courses.domain.CoursesPermissions.COHORTS_MANAGE_ALL;
import static com.aulaquest.courses.domain.CoursesPermissions.COHORTS_READ;
import static com.aulaquest.courses.domain.CoursesPermissions.COHORTS_READ_ALL;
import static com.aulaquest.courses.domain.CoursesPermissions.COHORTS_WRITE;
import static com.aulaquest.courses.domain.CoursesPermissions.COHORTS_WRITE_ALL;
import static com.aulaquest.courses.domain.CoursesPermissions.COURSE_BASES_READ;
import static com.aulaquest.courses.domain.CoursesPermissions.COURSE_BASES_WRITE;
import static com.aulaquest.courses.domain.CoursesPermissions.ENROLLMENTS_READ;
import static com.aulaquest.courses.domain.CoursesPermissions.ENROLLMENTS_SELF;
import static com.aulaquest.courses.domain.CoursesPermissions.ENROLLMENTS_WRITE;
import static com.aulaquest.courses.domain.CoursesPermissions.ROSTER_WRITE;

/**
 * Los permisos de {@code courses} por rol, del catálogo del sistema viejo ({@code course.*}). El
 * docente y el gestor escriben solo donde tienen papel; el gestor además activa, da de baja y maneja
 * los docentes de cualquier cohorte, y el administrador además ve, edita, archiva y resuelve
 * inscripciones en cualquiera. El alumno ve las suyas y se inscribe.
 */
@Component
class CoursesPermissionGrants implements PermissionGrants {

	private static final Set<String> TEACHING = Set.of(COURSE_BASES_READ, COURSE_BASES_WRITE, COHORTS_READ,
			COHORTS_CREATE, COHORTS_WRITE, ENROLLMENTS_READ, ENROLLMENTS_WRITE, CONTENTS_READ, CONTENTS_WRITE,
			ROSTER_WRITE);

	@Override
	public Set<String> forRole(String role) {
		return switch (role) {
			case "ADMIN" -> union(TEACHING, Set.of(COHORTS_READ_ALL, COHORTS_MANAGE_ALL, COHORTS_WRITE_ALL,
					COHORTS_ARCHIVE_ALL, ENROLLMENTS_SELF));
			case "GESTOR" -> union(TEACHING, Set.of(COHORTS_MANAGE_ALL));
			case "PROFESSOR" -> TEACHING;
			case "STUDENT" -> Set.of(COHORTS_READ, ENROLLMENTS_SELF, CONTENTS_READ);
			default -> Set.of();
		};
	}

	private static Set<String> union(Set<String> a, Set<String> b) {
		Set<String> all = new HashSet<>(a);
		all.addAll(b);
		return Set.copyOf(all);
	}
}
