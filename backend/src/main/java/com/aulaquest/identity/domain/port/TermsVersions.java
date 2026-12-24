package com.aulaquest.identity.domain.port;

import java.util.Optional;

import com.aulaquest.identity.domain.TermsVersion;

/** Las versiones publicadas por la organización del hilo. No se cambian ni se borran: no hay con qué. */
public interface TermsVersions {

	TermsVersion save(TermsVersion version);

	/** La vigente. */
	Optional<TermsVersion> findFirstByOrderByNumberDesc();
}
