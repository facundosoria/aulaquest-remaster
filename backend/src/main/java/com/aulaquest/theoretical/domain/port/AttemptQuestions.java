package com.aulaquest.theoretical.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.theoretical.domain.AttemptQuestion;

/** Las preguntas que recibió cada intento. */
public interface AttemptQuestions {

	AttemptQuestion save(AttemptQuestion question);

	List<AttemptQuestion> findByAttemptIdOrderByPosition(UUID attemptId);

	Optional<AttemptQuestion> findByAttemptIdAndPosition(UUID attemptId, int position);

	boolean existsByAttemptId(UUID attemptId);
}
