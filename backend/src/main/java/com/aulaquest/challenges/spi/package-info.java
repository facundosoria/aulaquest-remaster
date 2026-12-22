/**
 * Única entrada desde otros módulos: interfaces, records y eventos. Nunca entities.
 *
 * <p>Todo trabaja en la organización del hilo y, sin ella, lanza {@link IllegalStateException}. Lo de
 * otra organización no existe ({@code not-found} o vacío).
 *
 * <ul>
 *   <li>{@link com.aulaquest.challenges.spi.ChallengeDirectory}: un desafío por id
 *       ({@link com.aulaquest.challenges.spi.ChallengeSummary}): cohorte, tipo, estado.</li>
 *   <li>{@link com.aulaquest.challenges.spi.AttemptDirectory}: un intento
 *       ({@link com.aulaquest.challenges.spi.AttemptView}) y si su alumno ya ve la corrección.</li>
 *   <li>{@link com.aulaquest.challenges.spi.AttemptLocks}: bloquear un intento abierto para escribir en
 *       él (una respuesta). Lanza {@code not-found} y {@code attempt-closed}; {@code MANDATORY}.</li>
 *   <li>{@link com.aulaquest.challenges.spi.ChallengeContent}: al revés que los demás, lo implementa el
 *       módulo del contenido; {@code challenges} lo llama al publicar, al abrir y al cerrar.</li>
 *   <li>{@link com.aulaquest.challenges.spi.ChallengeResults}: los resultados de un alumno en la cohorte, con
 *       la XP de sus intentos ({@link com.aulaquest.challenges.spi.StudentChallengeResult}).</li>
 *   <li>{@link com.aulaquest.challenges.spi.AttemptOpeningCondition}: al revés que los demás, lo implementa
 *       quien pone condiciones para abrir un intento nuevo ({@code roadmap}); {@code challenges} lo llama
 *       con el resultado bloqueado y antes de reservar la vida, y un rechazo es 409
 *       {@code challenge-locked}. No escribe ni bloquea.</li>
 * </ul>
 *
 * <p><b>Orden de los bloqueos.</b> Abrir, entregar y vencer bloquean, en este orden, el resultado del
 * alumno en el desafío, el intento, lo que bloquee el contenido dentro de {@code prepare} o
 * {@code grade}, y al final la cuenta de {@code economy}. Guardar una respuesta bloquea solo el intento
 * ({@code AttemptLocks}) y <b>después</b> escribe lo suyo: un contenido que escriba antes de pedir el
 * intento se traba con la entrega, que ya tiene el intento y espera lo del contenido.
 *
 * <p>Los eventos están en {@link com.aulaquest.challenges.spi.event} y llegan después del commit.
 */
package com.aulaquest.challenges.spi;
