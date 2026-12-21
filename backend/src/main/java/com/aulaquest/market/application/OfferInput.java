package com.aulaquest.market.application;

import java.time.Instant;

import com.aulaquest.market.domain.rules.Mechanics;

/**
 * Lo que pide quien publica o edita una oferta. Al publicar, lo que no viene se copia de la plantilla;
 * al editar, un campo ausente o en {@code null} queda como estaba (una descripción vacía la borra).
 *
 * @param templateKey solo al publicar: al editar, la plantilla no cambia y pedirla es 400
 * @param active al publicar, {@code null} es activa
 */
public record OfferInput(String templateKey, String name, String description, Integer price, Integer totalStock,
		Instant expiresAt, Boolean active, Mechanics mechanics) {

	public OfferInput {
		mechanics = mechanics == null ? Mechanics.NONE : mechanics;
	}
}
