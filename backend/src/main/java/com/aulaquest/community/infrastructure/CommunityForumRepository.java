package com.aulaquest.community.infrastructure;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.community.domain.Forum;
import com.aulaquest.community.domain.port.Forums;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface CommunityForumRepository extends Repository<Forum, UUID>, Forums {

	/** Solo para {@link CommunityRowLocking}, que relee la fila: si ya estaba cargada, esto no la relee. */
	@Lock(LockModeType.PESSIMISTIC_READ)
	Optional<Forum> findSharedById(UUID id);

	/** Solo para {@link CommunityRowLocking}, que relee la fila. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Forum> findForUpdateById(UUID id);

	/** Solo para {@link CommunityRowLocking}: todos los de la cohorte, bloqueados en el orden de su id. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	List<Forum> findForUpdateByCohortIdOrderByIdAsc(UUID cohortId);
}
