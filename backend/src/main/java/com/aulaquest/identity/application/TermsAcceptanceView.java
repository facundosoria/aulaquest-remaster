package com.aulaquest.identity.application;

import java.time.Instant;

import com.aulaquest.identity.domain.TermsAcceptance;

public record TermsAcceptanceView(int version, Instant acceptedAt) {

	static TermsAcceptanceView of(TermsAcceptance acceptance) {
		return new TermsAcceptanceView(acceptance.number(), acceptance.acceptedAt());
	}
}
