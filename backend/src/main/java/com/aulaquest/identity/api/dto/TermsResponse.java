package com.aulaquest.identity.api.dto;

import java.time.Instant;

import com.aulaquest.identity.application.TermsVersionView;
import com.fasterxml.jackson.annotation.JsonInclude;

/** Sin ningún texto publicado, {@code version} es nula y lo demás no va. */
public record TermsResponse(Integer version,
		@JsonInclude(JsonInclude.Include.NON_NULL) String content,
		@JsonInclude(JsonInclude.Include.NON_NULL) String summary,
		@JsonInclude(JsonInclude.Include.NON_NULL) Instant publishedAt,
		@JsonInclude(JsonInclude.Include.NON_NULL) Instant requiredFrom) {

	public static TermsResponse none() {
		return new TermsResponse(null, null, null, null, null);
	}

	public static TermsResponse of(TermsVersionView view) {
		return new TermsResponse(view.version(), view.content(), view.summary(), view.publishedAt(),
				view.requiredFrom());
	}
}
