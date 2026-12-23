package com.aulaquest.identity.domain.port;

import com.aulaquest.identity.domain.AccountChange;

public interface AccountChanges {

	AccountChange save(AccountChange change);
}
