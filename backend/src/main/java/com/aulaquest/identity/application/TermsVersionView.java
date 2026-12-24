package com.aulaquest.identity.application;

import java.time.Instant;

import com.aulaquest.identity.domain.TermsVersion;

public record TermsVersionView(int version, String content, String summary, Instant publishedAt,
		Instant requiredFrom) {

	static TermsVersionView of(TermsVersion version) {
		return new TermsVersionView(version.number(), version.content(), version.summary(), version.publishedAt(),
				version.requiredFrom());
	}
}
