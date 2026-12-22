package com.aulaquest.ai.domain.port;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.ai.domain.TutorMessage;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Las conversaciones del tutor de la organización del hilo. */
public interface TutorMessages {

	TutorMessage save(TutorMessage message);

	/** La conversación de un intento; el orden lo pide la página. */
	Page<TutorMessage> findByAttemptId(UUID attemptId, Pageable pageable);

	/** Los últimos turnos de un intento, del más nuevo al más viejo. */
	List<TutorMessage> findByAttemptIdOrderByCreatedAtDescRoleDesc(UUID attemptId, Limit limit);

	/** Cuántos turnos de ese rol tiene un alumno en un desafío desde esa hora. */
	long countByStudentIdAndChallengeIdAndRoleAndCreatedAtGreaterThanEqual(UUID studentId, UUID challengeId,
			TutorMessage.Role role, Instant since);
}
