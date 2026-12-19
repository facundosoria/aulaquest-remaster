package com.aulaquest.theoretical.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.theoretical.domain.Answer;

/** Las respuestas de los intentos. Se escriben solo con el intento bloqueado ({@code AttemptLocks}). */
public interface Answers {

	Answer saveAndFlush(Answer answer);

	List<Answer> findByAttemptId(UUID attemptId);

	Optional<Answer> findByAttemptIdAndPosition(UUID attemptId, int position);
}
