package com.aulaquest.practical.domain.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.practical.domain.Submission;
import com.aulaquest.practical.domain.SubmissionStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

/**
 * Las entregas de la organización del hilo. Lo que se lee acá sin bloqueo sirve para consultar o para saber cuáles
 * mirar; una escritura se decide con la entrega bloqueada ({@link RowLocks}).
 */
public interface Submissions {

	Submission saveAndFlush(Submission submission);

	Optional<Submission> findById(UUID id);

	/** La entrega cuyo trabajo actual tiene esa clave. */
	Optional<Submission> findByRequestKey(String requestKey);

	/** Las de un intento, de la primera a la última. */
	List<Submission> findByAttemptIdOrderByNumberAsc(UUID attemptId);

	/** En ese estado sin cambios desde antes de esa hora, las más viejas primero; hasta 100 (las que siguen en cola). */
	List<Submission> findTop100ByStatusAndUpdatedAtBeforeOrderByUpdatedAtAscIdAsc(SubmissionStatus status,
			Instant before);

	/**
	 * Las de un estado, las cambiadas hace menos primero, de a páginas: para recorrer las que tienen nota. Cuáles
	 * tienen el intento abierto lo sabe {@code challenges}, no esta tabla.
	 */
	Slice<Submission> findByStatusOrderByUpdatedAtDescIdDesc(SubmissionStatus status, Pageable pageable);
}
