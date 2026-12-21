package com.aulaquest.community.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.community.domain.Forum;

/** Los foros de la organización del hilo. */
public interface Forums {

	/** Guarda ya: un foro nuevo choca contra el único de su lugar en este momento y no al confirmar. */
	Forum saveAndFlush(Forum forum);

	Optional<Forum> findById(UUID id);

	/** Los de la cohorte en el orden que eligió el personal; el lugar desempata. */
	List<Forum> findByCohortIdOrderByDisplayOrderAscSlotAsc(UUID cohortId);

	/** Cuántos tiene la cohorte, archivados incluidos: es el lugar del próximo. */
	int countByCohortId(UUID cohortId);
}
