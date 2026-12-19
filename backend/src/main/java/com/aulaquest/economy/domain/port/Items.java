package com.aulaquest.economy.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.economy.domain.Item;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** El inventario de la organización del hilo. */
public interface Items {

	Item saveAndFlush(Item item);

	Optional<Item> findByAccountIdAndOrderId(UUID accountId, UUID orderId);

	Page<Item> findByAccountId(UUID accountId, Pageable pageable);
}
