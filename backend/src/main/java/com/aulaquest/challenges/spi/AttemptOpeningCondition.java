package com.aulaquest.challenges.spi;

/**
 * Puerto invertido: lo implementa quien pone condiciones para abrir un intento ({@code roadmap}, con su camino), para
 * que {@code challenges} le pregunte sin depender de él (como {@code courses.spi.CohortArchiveCondition}).
 *
 * <p>{@code challenges} llama a todas las condiciones (los beans que haya) solo al abrir un intento <b>nuevo</b>:
 * retomar el abierto no pregunta. Las llama después de bloquear el resultado del alumno, de revisar que el desafío
 * está publicado y sin vencer y que el alumno cursa, y antes de crear el intento y de reservar la vida. La primera que
 * niega corta con 409 {@code challenge-locked} y su motivo; si alguna dice {@link AttemptKind#RECOVERY}, el intento es
 * de recuperación. Sin condiciones, todo se abre como antes.
 *
 * <p>Corre en la transacción de {@code challenges} ({@code MANDATORY}), en la organización del hilo. <b>No escribe ni
 * bloquea nada</b>: el orden de bloqueos de {@code challenges} (resultado, intento, contenido, cuenta) no cambia. Lee lo
 * confirmado; un cambio que llega a la vez se ve en la próxima apertura. Un rechazo es el {@link OpeningDecision#deny}:
 * una excepción es un error de programación y deshace la apertura.
 */
public interface AttemptOpeningCondition {

	OpeningDecision check(OpeningRequest request);
}
