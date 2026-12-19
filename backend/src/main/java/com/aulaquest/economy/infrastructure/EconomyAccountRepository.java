package com.aulaquest.economy.infrastructure;

import java.util.UUID;

import com.aulaquest.economy.domain.Account;
import com.aulaquest.economy.domain.port.Accounts;
import org.springframework.data.repository.Repository;

public interface EconomyAccountRepository extends Repository<Account, UUID>, Accounts {
}
