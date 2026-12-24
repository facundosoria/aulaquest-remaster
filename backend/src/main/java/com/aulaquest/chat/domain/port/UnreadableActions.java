package com.aulaquest.chat.domain.port;

import java.util.UUID;

/** Como {@link UnreadableMessages}, para el motivo de un registro de moderación. */
public interface UnreadableActions {

	void addAction(UUID actionId, UnreadableMessages.Reason reason, String keyId);
}
