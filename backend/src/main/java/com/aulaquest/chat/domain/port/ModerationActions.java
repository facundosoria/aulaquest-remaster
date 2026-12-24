package com.aulaquest.chat.domain.port;

import java.util.UUID;

import com.aulaquest.chat.domain.ModerationAction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** El registro de moderación de la organización del hilo: solo se agrega. */
public interface ModerationActions {

	ModerationAction save(ModerationAction action);

	Page<ModerationAction> findByRoomId(UUID roomId, Pageable pageable);
}
