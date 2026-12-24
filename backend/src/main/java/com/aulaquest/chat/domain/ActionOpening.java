package com.aulaquest.chat.domain;

import com.aulaquest.chat.domain.port.MessageSeal;
import com.aulaquest.chat.domain.port.UnreadableActions;
import jakarta.persistence.PostLoad;

/** Descifra el motivo de una {@link ModerationAction} al cargarla. Lo crea Spring para Hibernate. */
public class ActionOpening {

	private final MessageSeal seal;
	private final UnreadableActions unreadable;

	public ActionOpening(MessageSeal seal, UnreadableActions unreadable) {
		this.seal = seal;
		this.unreadable = unreadable;
	}

	@PostLoad
	void open(ModerationAction action) {
		action.openWith(seal, unreadable);
	}
}
