package com.aulaquest.identity.application;

import java.util.Set;

import com.aulaquest.identity.domain.TermsRule;

/**
 * Quién está dentro: su cuenta, su organización y lo que puede hacer.
 *
 * @param terms lo que le falta aceptar, o {@code null}; la respuesta de entrar no lo trae
 */
public record SessionView(AccountView account, OrganizationView organization, Set<String> permissions,
		TermsRule.Pending terms) {

	public SessionView(AccountView account, OrganizationView organization, Set<String> permissions) {
		this(account, organization, permissions, null);
	}
}
