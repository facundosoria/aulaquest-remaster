package com.aulaquest.practical.domain.port;

import java.util.Optional;

import com.aulaquest.practical.domain.GitConnection;

/** La conexión con GitHub de la organización del hilo. Se cambia con la fila bloqueada ({@link RowLocks}). */
public interface GitConnections {

	GitConnection saveAndFlush(GitConnection connection);

	/** La de la organización del hilo: hay como mucho una. */
	Optional<GitConnection> findFirstBy();
}
