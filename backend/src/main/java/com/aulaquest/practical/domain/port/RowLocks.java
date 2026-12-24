package com.aulaquest.practical.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.practical.domain.GitConnection;
import com.aulaquest.practical.domain.GitInstallFlow;
import com.aulaquest.practical.domain.PracticalContent;
import com.aulaquest.practical.domain.ReferenceRun;
import com.aulaquest.practical.domain.Submission;
import com.aulaquest.practical.domain.Workspace;

/**
 * Las filas bloqueadas ({@code SELECT … FOR UPDATE}) hasta el final de la transacción y <b>leídas de la base
 * después de tener el bloqueo</b> (una consulta con bloqueo de JPA devuelve la instancia que ya estaba cargada,
 * con lo que tenía antes de esperar). La hora se toma después del último bloqueo.
 *
 * <p>Orden en todo {@code practical} ({@code plan.md}, "Enfoque"): lo de {@code challenges} (resultado, intento),
 * después el espacio y después la entrega. Con una prueba de la solución: contenido, prueba, entrega y cola
 * ({@code grading-confianza/plan.md}).
 */
public interface RowLocks {

	/** La conexión de la organización del hilo. */
	Optional<GitConnection> lockConnection();

	/** El flujo con ese hash de {@code state}, de cualquier organización. */
	Optional<GitInstallFlow> lockInstallFlow(String stateHash);

	/** El contenido de un desafío de la organización del hilo. */
	Optional<PracticalContent> lockContent(UUID challengeId);

	/** La prueba de la solución de la organización del hilo. */
	Optional<ReferenceRun> lockReferenceRun(UUID runId);

	/** El espacio de un intento de la organización del hilo. */
	Optional<Workspace> lockWorkspace(UUID attemptId);

	/** La entrega de la organización del hilo. */
	Optional<Submission> lockSubmission(UUID submissionId);

	/** La entrega cuyo trabajo actual tiene esa clave; si mientras se esperaba pasó a otro trabajo, vacío. */
	Optional<Submission> lockSubmissionByKey(String requestKey);
}
