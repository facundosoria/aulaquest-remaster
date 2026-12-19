package com.aulaquest.theoretical.infrastructure;

import java.util.UUID;

import com.aulaquest.theoretical.domain.AttemptQuestion;
import com.aulaquest.theoretical.domain.port.AttemptQuestions;
import org.springframework.data.repository.Repository;

public interface AttemptQuestionRepository extends Repository<AttemptQuestion, UUID>, AttemptQuestions {
}
