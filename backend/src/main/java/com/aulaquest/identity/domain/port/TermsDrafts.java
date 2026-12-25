package com.aulaquest.identity.domain.port;

import java.util.Optional;

import com.aulaquest.identity.domain.TermsDraft;

/** El borrador de la organización del hilo. */
public interface TermsDrafts {

	/** Guarda ya, para responder con la revisión que quedó. */
	TermsDraft saveAndFlush(TermsDraft draft);

	Optional<TermsDraft> findFirstBy();

	void delete(TermsDraft draft);
}
