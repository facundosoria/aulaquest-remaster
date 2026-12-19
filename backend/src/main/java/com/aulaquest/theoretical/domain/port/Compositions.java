package com.aulaquest.theoretical.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.theoretical.domain.Composition;

/** Las composiciones de la organización del hilo, una por desafío. */
public interface Compositions {

	Composition saveAndFlush(Composition composition);

	Optional<Composition> findByChallengeId(UUID challengeId);
}
