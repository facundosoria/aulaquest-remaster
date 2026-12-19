package com.aulaquest.identity.infrastructure;

import java.util.UUID;

import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.port.Accounts;
import org.springframework.data.repository.Repository;

public interface AccountRepository extends Repository<Account, UUID>, Accounts {
}
