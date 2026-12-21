package com.aulaquest.roadmap.domain;

import java.util.Set;

/**
 * Los permisos de {@code roadmap}: seis en vez de los veintidós del viejo ({@code platform/registry/services.yml:2347-2573});
 * los que no tienen funcionalidad en esta spec no se crean. En qué cohorte vale cada uno lo decide
 * {@link RoadmapStanding} con el papel de quien pide.
 */
public final class RoadmapPermissions {

	/** Ver el camino de una cohorte con sus reglas, con papel en ella ({@code roadmap.graph.read}, {@code services.yml:2502-2508}). */
	public static final String ROADMAPS_READ = "roadmap.roadmaps.read";
	/** Armar el camino con papel de escritura ({@code roadmap.graph.write}, {@code services.yml:2509-2515}). */
	public static final String ROADMAPS_WRITE = "roadmap.roadmaps.write";
	/** Ver y armar el camino de cualquier cohorte de la organización ({@code roadmap.cohort.read} y {@code .write}, {@code services.yml:2459-2473}). */
	public static final String ROADMAPS_MANAGE_ALL = "roadmap.roadmaps.manage-all";
	/** Ver su propio camino, su XP y su nivel ({@code roadmap.student-progress.read}, {@code services.yml:2552-2558}). */
	public static final String PROGRESS_SELF = "roadmap.progress.self";
	/** Ver el de un alumno con papel en la cohorte ({@code roadmap.students-progress.read}, {@code services.yml:2567-2573}). */
	public static final String PROGRESS_READ = "roadmap.progress.read";
	/** Ver el de un alumno de cualquier cohorte (el administrador tenía {@code roadmap.cohort.read}). */
	public static final String PROGRESS_READ_ALL = "roadmap.progress.read-all";

	private RoadmapPermissions() {
	}

	/**
	 * Lo que da cada rol. El progreso de un alumno es del docente y del administrador, no del gestor: el viejo lo daba
	 * a {@code [ADMIN, PROFESSOR]} ({@code services.yml:2567-2573}).
	 */
	public static Set<String> forRole(String role) {
		return switch (role) {
			case "ADMIN" -> Set.of(ROADMAPS_READ, ROADMAPS_WRITE, ROADMAPS_MANAGE_ALL, PROGRESS_READ_ALL);
			case "GESTOR" -> Set.of(ROADMAPS_READ, ROADMAPS_WRITE, ROADMAPS_MANAGE_ALL);
			case "PROFESSOR" -> Set.of(ROADMAPS_READ, ROADMAPS_WRITE, PROGRESS_READ);
			case "STUDENT" -> Set.of(PROGRESS_SELF);
			default -> Set.of();
		};
	}
}
