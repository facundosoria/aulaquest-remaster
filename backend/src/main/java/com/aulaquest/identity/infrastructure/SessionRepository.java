package com.aulaquest.identity.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.Session;
import com.aulaquest.identity.domain.port.Sessions;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface SessionRepository extends Repository<Session, UUID>, Sessions {

	/** Para {@code IdentityRowLocking}, que después relee la fila. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select s from Session s where s.id = :id")
	Optional<Session> findForUpdateById(UUID id);

	/** Para {@code IdentityRowLocking}, que después relee las filas. En orden de id, siempre el mismo. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select s from Session s where s.accountId = :accountId and s.revokedAt is null order by s.id")
	List<Session> findForUpdateOpenByAccountId(UUID accountId);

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
