package com.aulaquest.identity.application;

import java.util.UUID;

import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.AccountStatus;
import com.aulaquest.identity.domain.Role;

/** Lo que sale de una cuenta hacia afuera de la capa de aplicación. Nunca el hash de la clave. */
public record AccountView(UUID id, String email, String firstNames, String lastNames, Role role,
		AccountStatus status, boolean mustChangePassword) {

	static AccountView of(Account account) {
		return new AccountView(account.id(), account.email(), account.firstNames(), account.lastNames(),
				account.role(), account.status(), account.mustChangePassword());
	}
}
