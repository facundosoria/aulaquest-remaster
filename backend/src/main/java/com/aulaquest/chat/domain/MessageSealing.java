package com.aulaquest.chat.domain;

import com.aulaquest.chat.domain.port.MessageSeal;
import com.aulaquest.chat.domain.port.UnreadableMessages;
import com.aulaquest.platform.spi.tenant.TenantScope;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PrePersist;

/**
 * Cifra el texto de un {@link Message} antes de insertarlo y lo descifra al cargarlo: la tabla solo tiene el valor
 * cifrado y el resto del código trabaja con el texto. Lo crea Spring para Hibernate.
 */
public class MessageSealing {

	private final MessageSeal seal;
	private final UnreadableMessages unreadable;

	public MessageSealing(MessageSeal seal, UnreadableMessages unreadable) {
		this.seal = seal;
		this.unreadable = unreadable;
	}

	@PrePersist
	void seal(Message message) {
		// La organización la pone Hibernate recién al insertar: es la del hilo, la misma que va a guardar.
		message.sealWith(seal, TenantScope.current()
				.orElseThrow(() -> new IllegalStateException("Un mensaje se guarda dentro de una organización")));
	}

	@PostLoad
	void open(Message message) {
		message.openWith(seal, unreadable);
	}
}
