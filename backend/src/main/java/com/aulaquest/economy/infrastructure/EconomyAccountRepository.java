package com.aulaquest.economy.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.economy.domain.Account;
import com.aulaquest.economy.domain.port.Accounts;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface EconomyAccountRepository extends Repository<Account, UUID>, Accounts {

	/** Solo para {@link AccountLocking}, que relee la fila: si la cuenta ya estaba cargada, esto no la relee. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Account> findForUpdateById(UUID id);

	/** Lo mismo, por cohorte y alumno. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Account> findForUpdateByCohortIdAndStudentId(UUID cohortId, UUID studentId);
}
