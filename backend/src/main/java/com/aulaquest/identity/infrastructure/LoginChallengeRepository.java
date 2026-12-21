package com.aulaquest.identity.infrastructure;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.LoginChallenge;
import com.aulaquest.identity.domain.port.LoginChallenges;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface LoginChallengeRepository extends Repository<LoginChallenge, UUID>, LoginChallenges {

	/** Para {@code IdentityRowLocking}, que después relee la fila. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select c from LoginChallenge c where c.id = :id")
	Optional<LoginChallenge> findForUpdate(UUID id);

	@Override
	@Modifying
	@Query("delete from LoginChallenge c where c.accountId = :accountId")
	int deleteByAccountId(UUID accountId);

	@Override
	@Modifying
	@Query("delete from LoginChallenge c where c.expiresAt < :now")
	int deleteExpiredBefore(Instant now);
}
