package com.aulaquest.market.api.dto;

import java.util.UUID;

/**
 * Comprar una unidad de una oferta.
 *
 * @param idempotencyKey la pone quien compra, de hasta 100 caracteres: repetir el pedido con la misma
 *     clave devuelve la misma compra
 */
public record OrderRequest(UUID offerId, String idempotencyKey) {
}
