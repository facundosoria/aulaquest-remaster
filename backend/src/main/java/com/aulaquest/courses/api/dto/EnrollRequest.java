package com.aulaquest.courses.api.dto;

/**
 * @param invitationCode el código de la cohorte; se compara sin mayúsculas ni espacios alrededor
 * @param studentNumber el legajo, de 1 a 30 caracteres
 */
public record EnrollRequest(String invitationCode, String studentNumber) {
}
