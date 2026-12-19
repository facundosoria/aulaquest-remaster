package com.aulaquest.theoretical.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.theoretical.domain.Question;
import com.aulaquest.theoretical.domain.port.Questions;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface QuestionRepository extends Repository<Question, UUID>, Questions {

	/** Solo para {@link TheoreticalRowLocking}, que relee la fila. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Question> findForUpdateById(UUID id);
}
