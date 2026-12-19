package com.aulaquest.economy.infrastructure;

import java.util.UUID;

import com.aulaquest.economy.domain.Item;
import com.aulaquest.economy.domain.port.Items;
import org.springframework.data.repository.Repository;

public interface ItemRepository extends Repository<Item, UUID>, Items {
}
