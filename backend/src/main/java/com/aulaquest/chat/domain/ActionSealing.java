package com.aulaquest.chat.domain;

import com.aulaquest.chat.domain.port.MessageSeal;
import com.aulaquest.platform.spi.tenant.TenantScope;
import jakarta.persistence.PrePersist;

/**
 * Cifra el motivo de una {@link ModerationAction} al insertarla. No hay descifrado al cargar: el registro solo se
 * agrega y ningún camino de la aplicación lo lee.
 */
public class ActionSealing {

	private final MessageSeal seal;

	public ActionSealing(MessageSeal seal) {
		this.seal = seal;
	}

	@PrePersist
	void seal(ModerationAction action) {
		action.sealWith(seal, TenantScope.current()
				.orElseThrow(() -> new IllegalStateException("Una acción se guarda dentro de una organización")));
	}
}
