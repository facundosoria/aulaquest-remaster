package com.aulaquest.challenges.spi;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * Puerto invertido: lo implementa el módulo del contenido de un tipo de desafío ({@code theoretical}
 * para {@link ChallengeKind#THEORETICAL}, {@code practical} para {@link ChallengeKind#PRACTICAL}).
 * {@code challenges} lo llama dentro de su transacción: no abre otra ni publica eventos. Una implementación por tipo; dos del mismo tipo frenan el arranque, salvo que
 * una sea {@code @Primary} (gana esa). Sin ninguna, publicar un desafío de ese tipo responde
 * {@code content-not-ready} con el motivo {@code NO_CONTENT_MODULE}.
 */
public interface ChallengeContent {

	ChallengeKind kind();

	/** Al publicar: vacío si el contenido está listo; si no, un código corto en mayúsculas (el {@code reason} del 409). */
	Optional<String> notReadyReason(UUID challengeId);

	/** Al publicar, en la misma transacción: el contenido no cambia más. */
	void freeze(UUID challengeId);

	/** Al abrir un intento: sortea y ordena lo que va a ver el alumno, y lo guarda para ese intento. */
	void prepare(OpenAttempt attempt);

	/**
	 * Al entregar o vencer, con el resultado y el intento bloqueados y antes de {@link #grade}. {@link GradingStart#READY}
	 * (lo que contesta un contenido que corrige en el momento): {@code grade} ya puede contestar.
	 * {@link GradingStart#PENDING}: el contenido arrancó la corrección en esta transacción y avisa con
	 * {@link AttemptCompletion#complete}; el intento queda abierto, en corrección.
	 *
	 * <p>Se vuelve a llamar cada vez que el alumno entrega un intento que ya está en corrección, con el mismo
	 * {@code by} de la primera vez: tiene que contestar lo mismo sin arrancar otra corrección mientras la anterior
	 * siga en curso, y {@code READY} si la nota ya está (el intento se cierra ahí).
	 *
	 * @param by quién lo cierra: el alumno al entregar, o su hora
	 */
	default GradingStart startGrading(UUID attemptId, ClosedBy by) {
		return GradingStart.READY;
	}

	/**
	 * Al cerrar un intento, con el intento bloqueado: la nota, de 0 a 100 con dos decimales. Se llama después de un
	 * {@link #startGrading} que contestó {@code READY}, o desde {@link AttemptCompletion#complete}.
	 */
	BigDecimal grade(UUID attemptId);
}
