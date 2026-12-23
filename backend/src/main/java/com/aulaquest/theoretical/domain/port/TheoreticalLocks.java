package com.aulaquest.theoretical.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.theoretical.domain.Composition;
import com.aulaquest.theoretical.domain.ManualGrading;
import com.aulaquest.theoretical.domain.Question;

/**
 * Las filas bloqueadas ({@code SELECT … FOR UPDATE}) hasta el final de la transacción y <b>leídas de la base
 * después de tener el bloqueo</b> (como {@code challenges.domain.port.RowLocks}). Editar una pregunta bloquea
 * la pregunta: dos ediciones a la vez no sacan el mismo número de versión. Componer y congelar bloquean la
 * composición: una composición no cambia después de congelada. Corregir a mano bloquea la corrección del intento: el
 * primero que guarda gana.
 */
public interface TheoreticalLocks {

	Optional<Question> lockQuestion(UUID questionId);

	Optional<Composition> lockComposition(UUID challengeId);

	Optional<ManualGrading> lockGrading(UUID attemptId);
}
