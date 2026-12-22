package com.aulaquest.challenges.spi;

import java.util.UUID;

/**
 * Con lo que el contenido avisa que la nota de un intento en corrección ya está
 * ({@link ChallengeContent#startGrading} había contestado {@link GradingStart#PENDING}).
 *
 * <p>Abre su propia transacción ({@code REQUIRES_NEW}), en la organización del hilo, y bloquea como la entrega:
 * el resultado del alumno, el intento, lo que bloquee el contenido en {@code grade} y la cuenta de
 * {@code economy}. Quien llama no puede tener bloqueada ninguna de esas filas: su transacción queda suspendida
 * y la de acá esperaría para siempre. El contenido confirma lo suyo (la nota) y recién después llama.
 */
public interface AttemptCompletion {

	/**
	 * Cierra un intento en corrección como lo hubiera cerrado la entrega: pide la nota al contenido
	 * ({@link ChallengeContent#grade}, sin volver a llamar a {@code startGrading}) y decide veredicto, premio, vida
	 * y resultado, con el {@code closedBy} que quedó anotado al pedir la corrección, aunque ya haya pasado su hora.
	 * Si el alumno ya no cursa, lo cancela y libera la vida.
	 *
	 * <p>Si el intento ya está cerrado (corregido o cancelado), no hace nada: dos avisos, o un aviso y una segunda
	 * entrega, liquidan una sola vez. Si no existe en la organización del hilo o está abierto sin corrección
	 * pedida, {@link IllegalStateException}: es un error de quien llama.
	 *
	 * <p>Si falla (la nota que {@code grade} no tiene, o {@code account-closed} de {@code economy} porque el alumno
	 * se retiró justo en el medio), se deshace entera y el intento sigue en corrección: quien llama reintenta.
	 */
	void complete(UUID attemptId);
}
