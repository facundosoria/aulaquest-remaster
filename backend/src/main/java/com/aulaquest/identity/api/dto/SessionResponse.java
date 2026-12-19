package com.aulaquest.identity.api.dto;

import java.time.Instant;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import com.aulaquest.identity.application.SessionView;

/** @param accessExpiresAt cuándo conviene renovar: pasado ese momento los pedidos responden 401 */
public record SessionResponse(AccountResponse account, OrganizationResponse organization, Set<String> permissions,
		Instant accessExpiresAt) {

	public record OrganizationResponse(UUID id, String slug, String name) {
	}

	public static SessionResponse of(SessionView session, Instant accessExpiresAt) {
		return new SessionResponse(AccountResponse.of(session.account()),
				new OrganizationResponse(session.organization().id(), session.organization().slug(),
						session.organization().name()),
				new TreeSet<>(session.permissions()), accessExpiresAt);
	}
}
