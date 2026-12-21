package com.aulaquest.identity.infrastructure;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.AttemptCounter;
import com.aulaquest.identity.domain.AttemptLimit;
import com.aulaquest.identity.domain.port.AttemptCounters;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface AttemptCounterRepository extends Repository<AttemptCounter, UUID>, AttemptCounters {

	/** Para {@code IdentityRowLocking}, que después relee la fila. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select c from AttemptCounter c where c.organizationId = :organizationId and c.bucket = :bucket "
			+ "and c.keyHash = :keyHash")
	Optional<AttemptCounter> findForUpdate(UUID organizationId, AttemptLimit bucket, String keyHash);

	@Override
	@Modifying
	@Query("delete from AttemptCounter c where c.updatedAt < :limit")
	int deleteUntouchedSince(Instant limit);
}
