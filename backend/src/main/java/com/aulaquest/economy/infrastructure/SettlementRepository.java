package com.aulaquest.economy.infrastructure;

import java.util.UUID;

import com.aulaquest.economy.domain.Settlement;
import com.aulaquest.economy.domain.port.Settlements;
import org.springframework.data.repository.Repository;

public interface SettlementRepository extends Repository<Settlement, UUID>, Settlements {
}
