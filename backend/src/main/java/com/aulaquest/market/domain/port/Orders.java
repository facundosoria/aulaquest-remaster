package com.aulaquest.market.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.market.domain.Order;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Las compras de la organización del hilo. */
public interface Orders {

	/** Guarda ya: la clave de idempotencia choca acá, antes del cobro, y el cobro necesita el id. */
	Order saveAndFlush(Order order);

	Optional<Order> findByStudentIdAndIdempotencyKey(UUID studentId, String idempotencyKey);

	Optional<Order> findByIdAndStudentId(UUID id, UUID studentId);

	Page<Order> findByStudentId(UUID studentId, Pageable pageable);

	Page<Order> findByStudentIdAndCohortId(UUID studentId, UUID cohortId, Pageable pageable);
}
