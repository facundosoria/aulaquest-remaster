package com.aulaquest.identity.application;

import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.AccountStatus;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.domain.port.Accounts;
import com.aulaquest.identity.spi.AccountDirectory;
import com.aulaquest.identity.spi.AccountSummary;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.data.domain.Limit;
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

	@Override
	@Transactional(readOnly = true)
	public Set<String> activatedStudents(Collection<String> emails) {
		requireOrganization();
		if (emails.size() > MAX_EMAILS) {
			throw new IllegalArgumentException("Se preguntan hasta " + MAX_EMAILS + " correos de una vez");
		}
		Set<String> asked = emails.stream().filter(Objects::nonNull).map(AccountDirectoryService::normalized)
				.collect(Collectors.toSet());
		if (asked.isEmpty()) {
			return Set.of();
		}
		Set<String> found = accounts
				.findByEmailInAndRoleAndStatusIn(asked, Role.STUDENT, EnumSet.of(AccountStatus.PENDING_COURSE,
						AccountStatus.ACTIVE, AccountStatus.SUSPENDED))
				.stream().map(Account::email).collect(Collectors.toSet());
		return emails.stream().filter(email -> email != null && found.contains(normalized(email)))
				.collect(Collectors.toSet());
	}

	@Override
	@Transactional(readOnly = true)
	public List<UUID> activatedIds(UUID after, int limit) {
		requireOrganization();
		if (limit < 1 || limit > MAX_IDS) {
			throw new IllegalArgumentException("Se traen de 1 a " + MAX_IDS + " cuentas de una vez");
		}
		// El id de ceros es el menor: así la primera tanda es la misma consulta que las demás.
		return accounts.findIdsAfter(EnumSet.of(AccountStatus.ACTIVE, AccountStatus.PENDING_COURSE),
				after == null ? new UUID(0, 0) : after, Limit.of(limit));
	}

	private static String normalized(String email) {
		return email.strip().toLowerCase(Locale.ROOT);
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
