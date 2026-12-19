package com.aulaquest.theoretical.domain.port;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.theoretical.domain.QuestionVersion;

/** Las versiones de las preguntas de la organización del hilo. Solo se agregan. */
public interface QuestionVersions {

	QuestionVersion save(QuestionVersion version);

	Optional<QuestionVersion> findById(UUID id);

	Optional<QuestionVersion> findByQuestionIdAndNumber(UUID questionId, int number);

	List<QuestionVersion> findByIdIn(Collection<UUID> ids);
}
