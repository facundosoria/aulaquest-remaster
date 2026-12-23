package com.aulaquest.theoretical.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.theoretical.domain.ManualGrading;

/** Los intentos que esperan (o esperaron) al docente. */
public interface ManualGradings {

	ManualGrading save(ManualGrading grading);

	Optional<ManualGrading> findByAttemptId(UUID attemptId);
}
