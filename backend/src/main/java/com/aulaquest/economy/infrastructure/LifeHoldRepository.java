package com.aulaquest.economy.infrastructure;

import java.util.UUID;

import com.aulaquest.economy.domain.LifeHold;
import com.aulaquest.economy.domain.port.LifeHolds;
import org.springframework.data.repository.Repository;

public interface LifeHoldRepository extends Repository<LifeHold, UUID>, LifeHolds {
}
