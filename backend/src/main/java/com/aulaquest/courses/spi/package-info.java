/**
 * Única entrada desde otros módulos: interfaces, records y eventos. Nunca entities.
 *
 * <p>Todo pregunta por la organización del hilo y, sin ella, lanza {@link IllegalStateException}.
 * Una cohorte dada de baja no existe para nadie.
 *
 * <ul>
 *   <li>{@link com.aulaquest.courses.spi.CohortDirectory}: una cohorte por id y las activas, como
 *       {@link com.aulaquest.courses.spi.CohortSummary} (materia, nombre, estado y fechas).</li>
 *   <li>{@link com.aulaquest.courses.spi.CohortRoster}: los alumnos validados y sin retirar de una
 *       cohorte, con nombre, legajo y fecha de inscripción
 *       ({@link com.aulaquest.courses.spi.RosterStudent}).</li>
 *   <li>{@link com.aulaquest.courses.spi.CohortMemberships}: el papel de una cuenta en una cohorte
 *       ({@link com.aulaquest.courses.spi.StaffRole}), las cohortes que da y si cursa una.</li>
 *   <li>{@link com.aulaquest.courses.spi.CohortArchiveCondition}: al revés que los demás, lo
 *       implementa otro módulo para frenar el archivo de una cohorte con su motivo.</li>
 * </ul>
 *
 * <p>Los eventos están en {@link com.aulaquest.courses.spi.event} y llegan después del commit:
 * {@code CohortActivated} (borrador a activa), {@code CohortArchived} (activa a archivada),
 * {@code StudentEnrolled} (una inscripción queda validada), {@code StudentUnenrolled} (se retira una
 * validada), {@code ProfessorAssigned} (se suma un docente, también al crear la cohorte) y
 * {@code ProfessorUnassigned} (se quita uno).
 */
package com.aulaquest.courses.spi;
