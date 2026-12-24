package com.aulaquest.identity.application;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.port.RowLocks;
import com.aulaquest.identity.spi.AccountLocks;
import com.aulaquest.identity.spi.AccountSummary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountLockService implements AccountLocks {

	private final RowLocks locks;

	public AccountLockService(RowLocks locks) {
		this.locks = locks;
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public List<AccountSummary> lockAll(Collection<UUID> accountIds) {
		return accountIds.stream().distinct().sorted(Comparator.comparing(UUID::toString)).map(locks::lockAccount)
				.flatMap(Optional::stream)
				.map(account -> new AccountSummary(account.id(), account.email(), account.firstNames(),
						account.lastNames(), account.role().name(), account.status().name()))
				.toList();
	}
}
