package com.aulaquest.theoretical.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.theoretical.domain.Question;
import com.aulaquest.theoretical.domain.rules.QuestionType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Las preguntas de la organización del hilo. */
public interface Questions {

	/** Guarda ya: la primera versión necesita el id de la pregunta. */
	Question saveAndFlush(Question question);

	Optional<Question> findById(UUID id);

	/** El banco de una cohorte: las no borradas. */
	Page<Question> findByCohortIdAndDeletedAtIsNull(UUID cohortId, Pageable pageable);

	Page<Question> findByCohortIdAndTypeAndDeletedAtIsNull(UUID cohortId, QuestionType type, Pageable pageable);
}
