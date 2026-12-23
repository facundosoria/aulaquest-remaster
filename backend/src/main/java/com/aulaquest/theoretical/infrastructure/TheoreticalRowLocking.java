package com.aulaquest.theoretical.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.theoretical.domain.Composition;
import com.aulaquest.theoretical.domain.ManualGrading;
import com.aulaquest.theoretical.domain.Question;
import com.aulaquest.theoretical.domain.port.TheoreticalLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;

/** Bloquea y relee: una consulta con bloqueo devuelve la instancia ya cargada en la transacción, sin lo nuevo. */
@Component
class TheoreticalRowLocking implements TheoreticalLocks {

	private final QuestionRepository questions;
	private final CompositionRepository compositions;
	private final ManualGradingRepository gradings;
	private final EntityManager entityManager;

	TheoreticalRowLocking(QuestionRepository questions, CompositionRepository compositions,
			ManualGradingRepository gradings, EntityManager entityManager) {
		this.questions = questions;
		this.compositions = compositions;
		this.gradings = gradings;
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

	@Override
	public Optional<ManualGrading> lockGrading(UUID attemptId) {
		return gradings.findForUpdateByAttemptId(attemptId).map(this::reread);
	}

	private <T> T reread(T locked) {
		entityManager.refresh(locked);
		return locked;
	}
}
