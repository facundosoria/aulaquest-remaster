package com.aulaquest.identity.application;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.port.Accounts;
import com.aulaquest.identity.spi.AccountDirectory;
import com.aulaquest.identity.spi.AccountSummary;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Las cuentas de la organización del hilo para los demás módulos ({@link AccountDirectory}). */
@Service
public class AccountDirectoryService implements AccountDirectory {

	private final Accounts accounts;

	public AccountDirectoryService(Accounts accounts) {
		this.accounts = accounts;
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<AccountSummary> find(UUID accountId) {
		requireOrganization();
		if (accountId == null) {
			return Optional.empty();
		}
		return accounts.findById(accountId).map(AccountDirectoryService::summary);
	}

	@Override
	@Transactional(readOnly = true)
	public List<AccountSummary> findAll(Collection<UUID> accountIds) {
		requireOrganization();
		Set<UUID> ids = accountIds.stream().filter(Objects::nonNull).collect(Collectors.toSet());
		if (ids.isEmpty()) {
			return List.of();
		}
		return accounts.findByIdIn(ids).stream().map(AccountDirectoryService::summary).toList();
	}

	/** Sin organización el filtro no deja ver nada: devolver vacío escondería un error de programación. */
	private static void requireOrganization() {
		if (TenantScope.current().isEmpty()) {
			throw new IllegalStateException("Sin organización en el hilo no se buscan cuentas");
		}
	}

	private static AccountSummary summary(Account account) {
		return new AccountSummary(account.id(), account.email(), account.firstNames(), account.lastNames(),
				account.role().name(), account.status().name());
	}
}
