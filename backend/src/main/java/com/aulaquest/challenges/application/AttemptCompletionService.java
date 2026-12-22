package com.aulaquest.challenges.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.aulaquest.challenges.domain.Attempt;
import com.aulaquest.challenges.domain.Result;
import com.aulaquest.challenges.domain.port.Attempts;
import com.aulaquest.challenges.domain.port.RowLocks;
import com.aulaquest.challenges.spi.AttemptCompletion;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static com.aulaquest.challenges.application.ChallengesSpiService.requireTenant;

/**
 * El aviso del contenido de que la nota de un intento en corrección ya está ({@code challenges.spi}). Abre su
 * transacción y bloquea como la entrega: el resultado del alumno y después el intento, releídos de la base
 * ({@link RowLocks}); después lo que bloquee el contenido en {@code grade} y al final la cuenta de {@code economy}.
 * La hora se toma después de los dos bloqueos, y lo que hay que hacer se decide con el intento ya releído: el
 * segundo de dos avisos a la vez, o el que esperó a una entrega, lo encuentra cerrado y no hace nada
 * ({@link AttemptCloser#complete}).
 */
@Service
public class AttemptCompletionService implements AttemptCompletion {

	private final Attempts attempts;
	private final RowLocks locks;
	private final AttemptCloser closer;
	private final Clock clock;

	public AttemptCompletionService(Attempts attempts, RowLocks locks, AttemptCloser closer, Clock clock) {
		this.attempts = attempts;
		this.locks = locks;
		this.closer = closer;
		this.clock = clock;
	}

	@Override
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void complete(UUID attemptId) {
		requireTenant();
		// La primera lectura solo dice de qué alumno y desafío es, para bloquear el resultado antes que el intento.
		Attempt found = attempts.findById(attemptId).orElseThrow(
				() -> new IllegalStateException("No existe el intento " + attemptId + " en la organización del hilo"));
		Result result = locks.lockResult(found.challengeId(), found.studentId()).orElseThrow();
		Attempt attempt = locks.lockAttempt(attemptId).orElseThrow();
		// En microsegundos, como lo guarda PostgreSQL.
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		closer.complete(result, attempt, now);
	}
}
