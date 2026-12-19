package com.aulaquest.theoretical.infrastructure;

import java.util.UUID;

import com.aulaquest.theoretical.domain.Answer;
import com.aulaquest.theoretical.domain.port.Answers;
import org.springframework.data.repository.Repository;

public interface AnswerRepository extends Repository<Answer, UUID>, Answers {
}
