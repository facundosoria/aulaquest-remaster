package com.aulaquest.community.domain.port;

import java.util.UUID;

import com.aulaquest.community.domain.ModerationAction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** El registro de moderación de la organización del hilo. Solo se agrega. */
public interface ModerationActions {

	ModerationAction saveAndFlush(ModerationAction action);

	/** Las acciones de una cohorte; el orden lo da {@code pageable}. */
	Page<ModerationAction> findByCohortId(UUID cohortId, Pageable pageable);
}
