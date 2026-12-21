package com.aulaquest.grading.spi;

import java.util.Optional;
import java.util.UUID;

/**
 * Consultar trabajos, siempre de la organización del hilo: uno de otra organización, o sin organización, es vacío.
 * Cada consulta corre en su propia transacción de solo lectura, o en la de quien llama si hay una. Un trabajo no se
 * borra: quien perdió un {@link com.aulaquest.grading.spi.event.GradingFinished} lo encuentra acá.
 */
public interface GradingJobs {

	Optional<GradingJobView> find(UUID jobId);

	Optional<GradingJobView> findByKey(String requester, String requestKey);
}
