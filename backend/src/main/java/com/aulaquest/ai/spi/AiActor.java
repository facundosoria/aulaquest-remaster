package com.aulaquest.ai.spi;

import java.util.Objects;
import java.util.UUID;

/**
 * Quién hace el pedido, para sus topes y su consumo. <b>No sale hacia el proveedor.</b>
 */
public record AiActor(UUID accountId) {

	public AiActor {
		Objects.requireNonNull(accountId, "Falta la cuenta");
	}
}
