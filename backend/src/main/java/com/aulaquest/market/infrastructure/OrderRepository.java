package com.aulaquest.market.infrastructure;

import java.util.UUID;

import com.aulaquest.market.domain.Order;
import com.aulaquest.market.domain.port.Orders;
import org.springframework.data.repository.Repository;

public interface OrderRepository extends Repository<Order, UUID>, Orders {
}
