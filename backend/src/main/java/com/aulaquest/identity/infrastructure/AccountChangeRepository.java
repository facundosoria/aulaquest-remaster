package com.aulaquest.identity.infrastructure;

import java.util.UUID;

import com.aulaquest.identity.domain.AccountChange;
import com.aulaquest.identity.domain.port.AccountChanges;
import org.springframework.data.repository.Repository;

public interface AccountChangeRepository extends Repository<AccountChange, UUID>, AccountChanges {
}
