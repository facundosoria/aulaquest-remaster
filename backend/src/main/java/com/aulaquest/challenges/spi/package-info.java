/**
 * Única entrada desde otros módulos: interfaces, records y eventos. Nunca entities.
 *
 * <p>Todo trabaja en la organización del hilo y, sin ella, lanza {@link IllegalStateException}. Lo de
 * otra organización no existe ({@code not-found} o vacío).
 *
 * <ul>
 *   <li>{@link com.aulaquest.challenges.spi.ChallengeDirectory}: un desafío por id
 *       ({@link com.aulaquest.challenges.spi.ChallengeSummary}): cohorte, tipo, estado.</li>
 *   <li>{@link com.aulaquest.challenges.spi.AttemptDirectory}: intentos, de a uno o por lote
 *       ({@link com.aulaquest.challenges.spi.AttemptView}) y si su alumno ya ve la corrección.</li>
 *   <li>{@link com.aulaquest.challenges.spi.AttemptLocks}: bloquear un intento abierto para escribir en
 *       él (una respuesta). Lanza {@code not-found} y {@code attempt-closed}, también para uno en corrección;
 *       {@code MANDATORY}.</li>
 *   <li>{@link com.aulaquest.challenges.spi.ChallengeContent}: al revés que los demás, lo implementa el
 *       módulo del contenido; {@code challenges} lo llama al publicar, al abrir y al cerrar.</li>
 *   <li>{@link com.aulaquest.challenges.spi.AttemptCompletion}: con lo que el contenido avisa que la nota de un
 *       intento en corrección ya está. Abre su transacción ({@code REQUIRES_NEW}).</li>
 *   <li>{@link com.aulaquest.challenges.spi.ChallengeResults}: los resultados de un alumno en la cohorte, con
 *       la XP de sus intentos ({@link com.aulaquest.challenges.spi.StudentChallengeResult}).</li>
 *   <li>{@link com.aulaquest.challenges.spi.AttemptOpeningCondition}: al revés que los demás, lo implementa
 *       quien pone condiciones para abrir un intento nuevo ({@code roadmap}); {@code challenges} lo llama
 *       con el resultado bloqueado y antes de reservar la vida, y un rechazo es 409
 *       {@code challenge-locked}. No escribe ni bloquea.</li>
 * </ul>
 *
 * <p><b>Orden de los bloqueos.</b> Abrir, entregar y vencer bloquean, en este orden, el resultado del
 * alumno en el desafío, el intento, lo que bloquee el contenido dentro de {@code prepare},
 * {@code startGrading} o {@code grade}, y al final la cuenta de {@code economy}. Guardar una respuesta bloquea solo el intento
 * ({@code AttemptLocks}) y <b>después</b> escribe lo suyo: un contenido que escriba antes de pedir el
 * intento se traba con la entrega, que ya tiene el intento y espera lo del contenido.
 *
 * <p><b>Corrección asíncrona.</b> Al entregar o vencer, con el resultado y el intento bloqueados y después de
 * ver que el alumno sigue cursando, {@code challenges} llama a {@code ChallengeContent.startGrading} <b>en la
 * transacción de la entrega</b> (o en la del vencimiento, una por intento, o en la de la apertura que lo encuentra
 * vencido). {@code READY} (lo que contesta por
 * defecto): sigue con {@code grade} y cierra en esa transacción. {@code PENDING}: el contenido arrancó la
 * corrección en esa misma transacción (si se deshace, se deshace con ella) y el intento queda abierto <b>en
 * corrección</b> ({@code gradingPending}), con la hora y quién lo iba a cerrar anotados. Mientras tanto:
 * {@code AttemptLocks.lockOpen} responde {@code attempt-closed}, antes y después de su hora; el vencimiento no
 * lo toma; abrir devuelve ese mismo intento; la cohorte y el desafío no se archivan; y otra entrega del alumno
 * vuelve a llamar a {@code startGrading}, con el {@code closedBy} anotado (si ahora contesta {@code READY}, se
 * cierra ahí).
 *
 * <p>Cuando la nota está, el contenido llama a {@code AttemptCompletion.complete}, que <b>abre su propia
 * transacción</b> ({@code REQUIRES_NEW}) y toma los mismos bloqueos en el mismo orden: resultado, intento, lo
 * del contenido dentro de {@code grade} (sin {@code startGrading}) y la cuenta de {@code economy}. Relee el
 * intento después de bloquearlo: si ya está cerrado, no hace nada. Como la transacción de quien llama queda
 * suspendida, quien llama <b>no puede tener bloqueada</b> ninguna de esas filas (ni lo que su {@code grade}
 * bloquea): confirma su nota y después avisa.
 *
 * <p>Los eventos están en {@link com.aulaquest.challenges.spi.event} y llegan después del commit.
 */
package com.aulaquest.challenges.spi;
