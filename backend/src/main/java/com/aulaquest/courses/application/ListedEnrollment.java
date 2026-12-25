package com.aulaquest.courses.application;

/**
 * Una inscripción de la lista de una cohorte, con quién es. Los datos de la persona son solo para quien puede ver esa
 * lista: no van en {@link EnrollmentView}, que también responde al alumno.
 */
public record ListedEnrollment(EnrollmentView enrollment, String firstNames, String lastNames, String email) {
}
