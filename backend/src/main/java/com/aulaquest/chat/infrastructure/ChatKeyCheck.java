package com.aulaquest.chat.infrastructure;

import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import com.aulaquest.chat.domain.KeyUse;
import com.aulaquest.chat.domain.port.KeyUses;

/**
 * Al arrancar avisa si la instalación escribió con una clave que ya no está configurada y anota la activa. Lee una
 * tabla de una fila por clave: preguntarle a los mensajes sería recorrerlos todos, de todas las organizaciones. Avisa
 * también de una clave que estuvo activa sin que se llegara a escribir con ella. No frena el arranque.
 */
@Component
class ChatKeyCheck {

	private static final Logger LOG = LoggerFactory.getLogger(ChatKeyCheck.class);

	private final KeyUses uses;
	private final AesGcmMessageSeal seal;
	private final Clock clock;

	ChatKeyCheck(KeyUses uses, AesGcmMessageSeal seal, Clock clock) {
		this.uses = uses;
		this.seal = seal;
		this.clock = clock;
	}

	@EventListener(ApplicationReadyEvent.class)
	void check() {
		try {
			Set<String> used = used();
			List<String> missing = used.stream().filter(id -> !seal.keyIds().contains(id)).sorted().toList();
			if (!missing.isEmpty()) {
				LOG.warn("Chat: hubo escritura con claves que no están configuradas: {}. Sus mensajes no se pueden "
						+ "leer hasta reponerlas en AULAQUEST_CHAT_ENCRYPTION_KEYS.", missing);
			}
			if (!used.contains(seal.activeKey())) {
				record(seal.activeKey());
			}
		}
		catch (RuntimeException unavailable) {
			// La base falló: es un aviso, la aplicación sigue.
			LOG.warn("Chat: no se pudo revisar con qué claves se escribió", unavailable);
		}
	}

	private Set<String> used() {
		return uses.findAll().stream().map(KeyUse::keyId).collect(Collectors.toSet());
	}

	/** Si otra instancia la anotó a la vez, la clave repetida no es un error: la fila ya está. */
	private void record(String keyId) {
		try {
			uses.save(new KeyUse(keyId, clock.instant()));
		}
		catch (DataIntegrityViolationException repeated) {
			if (!used().contains(keyId)) {
				throw repeated;
			}
		}
	}
}
