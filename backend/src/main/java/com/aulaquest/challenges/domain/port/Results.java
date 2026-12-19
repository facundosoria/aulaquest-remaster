package com.aulaquest.challenges.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.challenges.domain.Result;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Los resultados por alumno y desafío de la organización del hilo. */
public interface Results {

	/** Guarda ya: dos primeras aperturas a la vez chocan acá contra el único (desafío, alumno). */
	Result saveAndFlush(Result result);

	Optional<Result> findByChallengeIdAndStudentId(UUID challengeId, UUID studentId);

	Page<Result> findByChallengeId(UUID challengeId, Pageable pageable);

	List<Result> findByCohortIdAndStudentId(UUID cohortId, UUID studentId);
}
