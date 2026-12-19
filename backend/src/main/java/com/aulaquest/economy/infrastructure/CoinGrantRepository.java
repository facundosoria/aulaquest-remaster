package com.aulaquest.economy.infrastructure;

import java.util.UUID;

import com.aulaquest.economy.domain.CoinGrant;
import com.aulaquest.economy.domain.port.CoinGrants;
import org.springframework.data.repository.Repository;

public interface CoinGrantRepository extends Repository<CoinGrant, UUID>, CoinGrants {
}
