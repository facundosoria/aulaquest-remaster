package com.aulaquest.grading.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.grading.domain.GradingJob;
import com.aulaquest.grading.spi.JobStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Los trabajos de la organización del hilo. Se cambian con el trabajo bloqueado ({@link RowLocks#lockJob}); lo que
 * se lee acá sin bloqueo sirve para consultar, no para decidir una escritura.
 */
public interface Jobs {

	/** Guarda ya: la entrada de la cola necesita su id, y la clave repetida tiene que chocar acá. */
	GradingJob saveAndFlush(GradingJob job);

	Optional<GradingJob> findById(UUID id);

	Optional<GradingJob> findByRequesterAndRequestKey(String requester, String requestKey);

	Page<GradingJob> findByStatus(JobStatus status, Pageable pageable);

	Page<GradingJob> findAllBy(Pageable pageable);
}
