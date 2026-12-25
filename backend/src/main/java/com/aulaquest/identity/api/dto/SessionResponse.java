package com.aulaquest.identity.api.dto;

import java.time.Instant;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import com.aulaquest.identity.application.SessionView;
import com.aulaquest.identity.domain.TermsRule;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * @param accessExpiresAt cuándo conviene renovar: pasado ese momento los pedidos responden 401
 * @param terms lo que falta aceptar; si no falta nada, no va
 */
public record SessionResponse(AccountResponse account, OrganizationResponse organization, Set<String> permissions,
		Instant accessExpiresAt, @JsonInclude(JsonInclude.Include.NON_NULL) PendingTerms terms) {

	public record PendingTerms(int version, Instant requiredFrom, boolean blocking) {

		private static PendingTerms of(TermsRule.Pending pending) {
			return pending == null ? null
					: new PendingTerms(pending.version(), pending.requiredFrom(), pending.blocking());
		}
	}

	public record OrganizationResponse(UUID id, String slug, String name) {
	}

	public static SessionResponse of(SessionView session, Instant accessExpiresAt) {
		return new SessionResponse(AccountResponse.of(session.account()),
				new OrganizationResponse(session.organization().id(), session.organization().slug(),
						session.organization().name()),
				new TreeSet<>(session.permissions()), accessExpiresAt, PendingTerms.of(session.terms()));
	}
}
