package com.aulaquest.challenges.spi;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * Puerto invertido: lo implementa el módulo del contenido de un tipo de desafío ({@code theoretical}
 * para {@link ChallengeKind#THEORETICAL}). {@code challenges} lo llama dentro de su transacción: no abre
 * otra ni publica eventos. Una implementación por tipo; dos del mismo tipo frenan el arranque, salvo que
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

	/** Al cerrar un intento, con el intento bloqueado: la nota, de 0 a 100 con dos decimales. */
	BigDecimal grade(UUID attemptId);
}
