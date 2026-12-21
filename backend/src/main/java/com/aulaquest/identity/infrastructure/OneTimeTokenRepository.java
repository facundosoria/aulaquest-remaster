package com.aulaquest.identity.infrastructure;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.OneTimeToken;
import com.aulaquest.identity.domain.port.OneTimeTokens;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface OneTimeTokenRepository extends Repository<OneTimeToken, UUID>, OneTimeTokens {

	/** Para {@code IdentityRowLocking}, que después relee la fila. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select t from OneTimeToken t where t.tokenHash = :tokenHash")
	Optional<OneTimeToken> findForUpdate(String tokenHash);

	@Override
	@Modifying
	@Query("delete from OneTimeToken t where t.accountId = :accountId and t.purpose = :purpose")
	int deleteByAccountIdAndPurpose(UUID accountId, OneTimeToken.Purpose purpose);

	@Override
	@Modifying
	@Query("delete from OneTimeToken t where t.expiresAt < :now")
	int deleteExpiredBefore(Instant now);
}
