package com.aulaquest.chat.domain.port;

import com.aulaquest.chat.domain.ModerationAction;

/** El registro de moderación de la organización del hilo: solo se agrega. */
public interface ModerationActions {

	ModerationAction save(ModerationAction action);
}
