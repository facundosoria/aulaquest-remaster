package com.aulaquest.identity.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.AccountChange;

public interface AccountChanges {

	AccountChange save(AccountChange change);

	Optional<AccountChange> findFirstByAccountIdAndActionOrderByCreatedAtDesc(UUID accountId,
			AccountChange.Action action);
}
