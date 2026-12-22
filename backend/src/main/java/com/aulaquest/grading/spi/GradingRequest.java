package com.aulaquest.grading.spi;

import java.util.UUID;

/**
 * Un pedido de corrección.
 *
 * @param requester      el módulo que encola, de 1 a 30 letras minúsculas ({@code practical}); tiene que haber un
 *                       {@link GradingSources} con ese nombre
 * @param requestKey     la clave del pedido para quien encola, de 1 a 100 caracteres: la misma clave con los mismos
 *                       datos es el mismo trabajo
 * @param studentId      el alumno, o {@code null} si no es de un alumno (la prueba del docente): solo cuenta en el
 *                       cupo de la cola
 * @param timeoutSeconds entre el mínimo y el máximo del perfil; {@code null} es el de por defecto
 * @param memoryMb       entre el mínimo y el máximo del perfil; {@code null} es el de por defecto
 * @param sourceRef      referencia opaca al código, de 1 a 500 caracteres; la entiende {@link GradingSources#open}
 * @param testsRef       referencia opaca a las pruebas, de 1 a 500 caracteres
 * @param runPlanJson    el plan de corrida (qué suites, cuántos puntos), un objeto JSON de hasta 256 KiB en UTF-8
 *                       que {@code grading} no interpreta: se lo pasa al worker tal cual
 */
public record GradingRequest(String requester, String requestKey, UUID studentId, GradingProfile profile,
		Integer timeoutSeconds, Integer memoryMb, String sourceRef, String testsRef, String runPlanJson) {
}
