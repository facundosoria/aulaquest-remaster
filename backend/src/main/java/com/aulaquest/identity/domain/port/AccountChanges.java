package com.aulaquest.identity.domain.port;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.AccountChange;

public interface AccountChanges {

	AccountChange save(AccountChange change);

	Optional<AccountChange> findFirstByAccountIdAndActionOrderByCreatedAtDesc(UUID accountId,
			AccountChange.Action action);

	/** La última de esa acción entre varias cuentas. */
	Optional<AccountChange> findFirstByAccountIdInAndActionOrderByCreatedAtDesc(Collection<UUID> accountIds,
			AccountChange.Action action);
}
