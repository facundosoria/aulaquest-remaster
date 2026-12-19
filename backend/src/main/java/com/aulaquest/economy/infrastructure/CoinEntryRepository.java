package com.aulaquest.economy.infrastructure;

import java.util.UUID;

import com.aulaquest.economy.domain.CoinEntry;
import com.aulaquest.economy.domain.port.CoinEntries;
import org.springframework.data.repository.Repository;

public interface CoinEntryRepository extends Repository<CoinEntry, UUID>, CoinEntries {
}
