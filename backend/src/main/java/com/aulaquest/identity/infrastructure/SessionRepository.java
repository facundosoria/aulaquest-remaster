package com.aulaquest.identity.infrastructure;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.identity.domain.Session;
import com.aulaquest.identity.domain.port.Sessions;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface SessionRepository extends Repository<Session, UUID>, Sessions {

	@Override
	@Modifying
	@Query("update Session s set s.refreshedAt = :now, s.expiresAt = :expiresAt where s.id = :id and s.revokedAt is null")
	int renew(UUID id, Instant now, Instant expiresAt);

	@Override
	@Modifying
	@Query("update Session s set s.revokedAt = :now, s.revokedReason = :reason where s.id = :id and s.revokedAt is null")
	int revoke(UUID id, Instant now, String reason);

	@Override
	@Modifying
	@Query("update Session s set s.revokedAt = :now, s.revokedReason = :reason where s.accountId = :accountId "
			+ "and s.revokedAt is null")
	int revokeAllOf(UUID accountId, Instant now, String reason);

	@Override
	@Modifying
	@Query("delete from Session s where s.expiresAt < :now")
	int deleteExpiredBefore(Instant now);
}
