package com.aulaquest.challenges.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.challenges.domain.GradeRevision;

/** El historial de revisiones de la organización del hilo. Solo se agrega, con el intento bloqueado. */
public interface GradeRevisions {

	GradeRevision saveAndFlush(GradeRevision revision);

	Optional<GradeRevision> findByRequestId(UUID requestId);

	List<GradeRevision> findByAttemptIdOrderByNumberDesc(UUID attemptId);
}
