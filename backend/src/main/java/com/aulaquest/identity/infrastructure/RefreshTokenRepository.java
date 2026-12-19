package com.aulaquest.identity.infrastructure;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.identity.domain.RefreshToken;
import com.aulaquest.identity.domain.port.RefreshTokens;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface RefreshTokenRepository extends Repository<RefreshToken, UUID>, RefreshTokens {

	@Override
	@Modifying
	@Query("update RefreshToken t set t.usedAt = :now where t.id = :id and t.usedAt is null")
	int markUsed(UUID id, Instant now);

	@Override
	@Modifying
	@Query("delete from RefreshToken t where t.sessionId = :sessionId and t.createdAt < :limit")
	int deleteCreatedBefore(UUID sessionId, Instant limit);
}
