package com.aulaquest.courses.application;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.aulaquest.identity.spi.AccountDirectory;
import com.aulaquest.identity.spi.AccountSummary;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.springframework.stereotype.Component;

/**
 * Quién puede dar una cohorte: una cuenta activa de la organización que no sea alumno
 * ({@code PLAN.md} §11 n.º 44). Una de otra organización no existe para {@link AccountDirectory}.
 */
@Component
class ProfessorAccounts {

	private final AccountDirectory accounts;

	ProfessorAccounts(AccountDirectory accounts) {
		this.accounts = accounts;
	}

	/** @throws ProblemException 400 si alguna no puede dar cohortes */
	void requireTeachers(Collection<UUID> accountIds) {
		Map<UUID, AccountSummary> found = byId(accountIds);
		for (UUID id : accountIds) {
			AccountSummary account = found.get(id);
			if (account == null || !account.isActive() || account.isStudent()) {
				throw new ProblemException(ProblemType.VALIDATION_ERROR,
						"La cuenta " + id + " no puede dar cohortes: tiene que ser una cuenta activa de la "
								+ "organización y no de alumno.", Map.of("accountId", id));
			}
		}
	}

	Map<UUID, AccountSummary> byId(Collection<UUID> accountIds) {
		List<AccountSummary> found = accounts.findAll(Set.copyOf(accountIds));
		return found.stream().collect(Collectors.toMap(AccountSummary::id, Function.identity()));
	}
}
