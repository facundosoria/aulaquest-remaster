package com.aulaquest.challenges.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.challenges.domain.Attempt;
import com.aulaquest.challenges.domain.Challenge;
import com.aulaquest.challenges.domain.Result;

/**
 * Las filas bloqueadas ({@code SELECT … FOR UPDATE}) hasta el final de la transacción y <b>leídas de la
 * base después de tener el bloqueo</b>: una consulta con bloqueo de JPA devuelve la instancia que ya
 * estaba cargada en la transacción, con lo que tenía antes de esperar ({@code economy}, {@code PLAN.md}
 * §11 n.º 121).
 *
 * <p>Orden de los bloqueos en todo {@code challenges}: el desafío, el resultado del alumno en el
 * desafío, el intento, lo que bloquee el contenido y al final la cuenta de {@code economy}. La cohorte
 * de {@code courses} se bloquea para compartir ({@code CohortMemberships.confirmStudying}) y nadie que
 * la tenga para escribir espera filas de {@code challenges}.
 */
public interface RowLocks {

	/** Para cambiarlo: editar, publicar, archivar. */
	Optional<Challenge> lockChallenge(UUID challengeId);

	/** Para compartir ({@code FOR SHARE}): abrir un intento no deja archivarlo en el medio. */
	Optional<Challenge> shareChallenge(UUID challengeId);

	Optional<Result> lockResult(UUID challengeId, UUID studentId);

	Optional<Attempt> lockAttempt(UUID attemptId);
}
