package com.aulaquest.economy.infrastructure;

import java.util.UUID;

import com.aulaquest.economy.domain.LifeEntry;
import com.aulaquest.economy.domain.port.LifeEntries;
import org.springframework.data.repository.Repository;

public interface LifeEntryRepository extends Repository<LifeEntry, UUID>, LifeEntries {
}
