package com.aulaquest.chat.domain;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.aulaquest.chat.domain.port.MessageSeal;
import com.aulaquest.platform.spi.tenant.TenantScope;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PrePersist;

/**
 * Cifra el texto de un {@link Message} antes de insertarlo y lo descifra al cargarlo: la tabla solo tiene el valor
 * cifrado y el resto del código trabaja con el texto. Lo crea Spring para Hibernate.
 */
public class MessageSealing {

	private static final Logger LOG = LoggerFactory.getLogger(MessageSealing.class);

	private final MessageSeal seal;

	public MessageSealing(MessageSeal seal) {
		this.seal = seal;
	}

	@PrePersist
	void seal(Message message) {
		// La organización la pone Hibernate recién al insertar: es la del hilo, la misma que va a guardar.
		message.sealWith(seal, TenantScope.current()
				.orElseThrow(() -> new IllegalStateException("Un mensaje se guarda dentro de una organización")));
	}

	@PostLoad
	void open(Message message) {
		if (!message.openWith(seal)) {
			// Solo el id: ni el texto, ni el valor guardado, ni la clave.
			LOG.error("El mensaje de chat {} no se pudo descifrar", message.id());
		}
	}
}
