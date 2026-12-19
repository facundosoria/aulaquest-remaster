package com.aulaquest.theoretical.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.theoretical.domain.Composition;
import com.aulaquest.theoretical.domain.Question;
import com.aulaquest.theoretical.domain.port.TheoreticalLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;

/** Bloquea y relee: una consulta con bloqueo devuelve la instancia ya cargada en la transacción, sin lo nuevo. */
@Component
class TheoreticalRowLocking implements TheoreticalLocks {

	private final QuestionRepository questions;
	private final CompositionRepository compositions;
	private final EntityManager entityManager;

	TheoreticalRowLocking(QuestionRepository questions, CompositionRepository compositions, EntityManager entityManager) {
		this.questions = questions;
		this.compositions = compositions;
		this.entityManager = entityManager;
	}

	@Override
	public Optional<Question> lockQuestion(UUID questionId) {
		return questions.findForUpdateById(questionId).map(this::reread);
	}

	@Override
	public Optional<Composition> lockComposition(UUID challengeId) {
		return compositions.findForUpdateByChallengeId(challengeId).map(this::reread);
	}

	private <T> T reread(T locked) {
		entityManager.refresh(locked);
		return locked;
	}
}
