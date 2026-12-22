package com.aulaquest.ai.infrastructure;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.ai.domain.QuotaCounter;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

/** Solo para {@link QuotaLocking}, que relee la fila: si ya estaba cargada, el bloqueo no la relee. */
public interface QuotaCounterRepository extends Repository<QuotaCounter, UUID> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<QuotaCounter> findForUpdateByDayAndScope(LocalDate day, QuotaCounter.Scope scope);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<QuotaCounter> findForUpdateByDayAndScopeAndAccountId(LocalDate day, QuotaCounter.Scope scope,
			UUID accountId);

	QuotaCounter saveAndFlush(QuotaCounter counter);
}
