package com.aulaquest.community.domain.port;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.community.domain.TargetType;
import com.aulaquest.community.domain.Vote;

/** Los votos de la organización del hilo. Se cambian con lo votado bloqueado ({@link RowLocks}). */
public interface Votes {

	Vote saveAndFlush(Vote vote);

	void delete(Vote vote);

	Optional<Vote> findByTargetTypeAndTargetIdAndVoterId(TargetType targetType, UUID targetId, UUID voterId);

	List<Vote> findByTargetTypeAndTargetIdInAndVoterId(TargetType targetType, Collection<UUID> targetIds, UUID voterId);
}
