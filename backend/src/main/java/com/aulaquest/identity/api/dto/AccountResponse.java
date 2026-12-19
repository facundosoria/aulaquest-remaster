package com.aulaquest.identity.api.dto;

import java.util.UUID;

import com.aulaquest.identity.application.AccountView;
import com.aulaquest.identity.domain.AccountStatus;
import com.aulaquest.identity.domain.Role;

public record AccountResponse(UUID id, String email, String firstNames, String lastNames, Role role,
		AccountStatus status, boolean mustChangePassword) {

	public static AccountResponse of(AccountView account) {
		return new AccountResponse(account.id(), account.email(), account.firstNames(), account.lastNames(),
				account.role(), account.status(), account.mustChangePassword());
	}
}
