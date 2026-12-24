package com.aulaquest.challenges.domain;

import java.util.Optional;
import java.util.Set;

import com.aulaquest.courses.spi.StaffRole;

import static com.aulaquest.challenges.domain.ChallengesPermissions.ATTEMPTS_SELF;
import static com.aulaquest.challenges.domain.ChallengesPermissions.CHALLENGES_MANAGE_ALL;
import static com.aulaquest.challenges.domain.ChallengesPermissions.CHALLENGES_READ;
import static com.aulaquest.challenges.domain.ChallengesPermissions.CHALLENGES_WRITE;
import static com.aulaquest.challenges.domain.ChallengesPermissions.RESULTS_CORRECT;
import static com.aulaquest.challenges.domain.ChallengesPermissions.RESULTS_READ;

/**
 * Qué puede hacer alguien con los desafíos de una cohorte. Es la única regla de acceso de
 * {@code challenges}: cada método exige el permiso de la acción <em>y</em> el alcance (un papel en la
 * cohorte, ser alumno validado, o el permiso sobre toda la organización).
 *
 * <p>Como el viejo: el administrador escribía cualquier desafío; con cohorte, el papel de docente o
 * gestor escribía y el de solo lectura leía ({@code ec/challenges/service/ChallengeAccess.java:37-39},
 * {@code :276-288}); abrir y entregar, el alumno ({@code reg:2237-2243}); los resultados, el personal
 * con asignación ({@code ec/progress/service/ProgressAccessPolicy.java:86-90}).
 *
 * @param role su papel en la cohorte, si la da
 * @param validatedStudent si cursa la cohorte (inscripción validada y sin retirar)
 * @param permissions los de su sesión
 */
public record ChallengesAccess(Optional<StaffRole> role, boolean validatedStudent, Set<String> permissions) {

	public ChallengesAccess {
		permissions = Set.copyOf(permissions);
	}

	/** Ver los desafíos de la cohorte en todos los estados: cualquier papel, también solo lectura, o el administrador. */
	public boolean canSeeAll() {
		return (has(CHALLENGES_READ) && role.isPresent()) || has(CHALLENGES_MANAGE_ALL);
	}

	/** Crear, editar, publicar y archivar: papel de gestor o docente, o el administrador. */
	public boolean canWrite() {
		return (has(CHALLENGES_WRITE) && role.map(StaffRole::canWrite).orElse(false)) || has(CHALLENGES_MANAGE_ALL);
	}

	/** Los resultados de un desafío y los intentos de los alumnos: cualquier papel, o el administrador. */
	public boolean canSeeResults() {
		return (has(RESULTS_READ) && role.isPresent()) || has(CHALLENGES_MANAGE_ALL);
	}

	/** Corregir notas: papel de gestor o docente. El administrador sin papel, no. */
	public boolean canCorrect() {
		return has(RESULTS_CORRECT) && role.map(StaffRole::canWrite).orElse(false);
	}

	/** Ver los publicados, abrir, entregar y ver lo suyo: el alumno que cursa la cohorte. */
	public boolean canAttempt() {
		return has(ATTEMPTS_SELF) && validatedStudent;
	}

	/** Lo propio, aunque ya no curse (sus intentos y resultados siguen siendo suyos). */
	public static boolean canSeeOwn(Set<String> permissions) {
		return permissions.contains(ATTEMPTS_SELF);
	}

	private boolean has(String permission) {
		return permissions.contains(permission);
	}
}
