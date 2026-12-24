package com.aulaquest.identity.domain.port;

import com.aulaquest.identity.domain.TermsAcceptance;

/** Las constancias de la organización del hilo. Solo se insertan. */
public interface TermsAcceptances {

	TermsAcceptance save(TermsAcceptance acceptance);
}
