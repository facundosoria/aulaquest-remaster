package com.aulaquest.identity.domain.port;

import java.time.Instant;

import com.aulaquest.identity.domain.AttemptCounter;

public interface AttemptCounters {

	AttemptCounter save(AttemptCounter counter);

	/** Borra los que nadie toca desde {@code limit}. */
	int deleteUntouchedSince(Instant limit);
}
