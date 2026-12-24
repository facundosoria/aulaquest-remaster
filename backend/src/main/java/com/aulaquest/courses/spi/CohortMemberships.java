package com.aulaquest.courses.spi;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Qué es una cuenta en una cohorte. El papel es por cohorte y no sale del rol de la cuenta: un
 * docente puede ser de solo lectura en una y docente en otra. Pero el papel de quien hoy es alumno no
 * cuenta en ninguna de las consultas de docentes. Una cohorte dada de baja no cuenta.
 * Sin organización en el hilo lanza {@link IllegalStateException}.
 */
public interface CohortMemberships {

	/** El papel que tiene asignado en la cohorte, o vacío si no da esa cohorte. */
	Optional<StaffRole> staffRole(UUID cohortId, UUID accountId);

	/** Las cohortes en que tiene un papel, de cualquier estado. */
	Set<UUID> cohortsWhereStaff(UUID accountId);

	/**
	 * Quién da la cohorte y con qué papel (gestor, docente y de solo lectura), en el orden en que se
	 * asignaron. Una cohorte archivada los da; una dada de baja, que no existe o es de otra organización
	 * da la lista vacía.
	 */
	List<StaffMember> staff(UUID cohortId);

	/** Si la cursa: tiene una inscripción validada y sin retirar. */
	boolean isValidatedStudent(UUID cohortId, UUID accountId);

	/**
	 * Las cohortes que la cuenta cursa: con una inscripción validada y sin retirar, de cualquier estado
	 * (una archivada cuenta). Una pendiente o rechazada no cuenta, ni una cohorte dada de baja.
	 */
	Set<UUID> cohortsWhereStudent(UUID accountId);

	/**
	 * Si la cursa en una cohorte que no está archivada, ordenado contra el retiro y el archivo: deja la
	 * cohorte bloqueada para compartir ({@code FOR SHARE}) hasta el final de la transacción de quien llama.
	 * Un retiro o un archivo en curso termina antes de que esto responda (y la respuesta lo ve); uno que
	 * empieza después espera a que quien llama confirme. Corre en la transacción de quien llama
	 * ({@code MANDATORY}), que tiene que poder escribir: PostgreSQL no bloquea en una de solo lectura.
	 */
	boolean confirmStudying(UUID cohortId, UUID accountId);

	/**
	 * Si la cohorte sigue sin archivar, ordenado contra el archivo, como {@link #confirmStudying} pero sin pedir
	 * inscripción: es para quien escribe en otro módulo sin ser alumno (el personal). Deja la cohorte bloqueada para
	 * compartir ({@code FOR SHARE}) hasta el final de la transacción de quien llama; un archivo en curso termina
	 * antes de que esto responda (y la respuesta lo ve), y uno que empieza después espera a que quien llama confirme.
	 * Una cohorte que no existe, de otra organización o dada de baja es {@code false}. Corre en la transacción de
	 * quien llama ({@code MANDATORY}), que tiene que poder escribir.
	 */
	boolean confirmOpen(UUID cohortId);
}
