package com.aulaquest.practical.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.practical.domain.Workspace;

/** Los espacios de trabajo de la organización del hilo. Se cambian con la fila bloqueada ({@link RowLocks}). */
public interface Workspaces {

	Workspace saveAndFlush(Workspace workspace);

	Optional<Workspace> findByAttemptId(UUID attemptId);
}
