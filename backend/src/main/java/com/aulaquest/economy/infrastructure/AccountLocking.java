package com.aulaquest.economy.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.economy.domain.Account;
import com.aulaquest.economy.domain.port.AccountLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;

/**
 * Bloquea con la consulta del repositorio (que filtra por organización) y después relee la fila: si la
 * cuenta ya estaba cargada en la transacción, Hibernate devuelve esa instancia con lo que tenía antes de
 * esperar el bloqueo, y {@code refresh} la pisa con lo que hay en la base.
 */
@Component
class AccountLocking implements AccountLocks {

	private final EconomyAccountRepository repository;
	private final EntityManager entityManager;

	AccountLocking(EconomyAccountRepository repository, EntityManager entityManager) {
		this.repository = repository;
		this.entityManager = entityManager;
	}

	@Override
	public Optional<Account> lock(UUID accountId) {
		return repository.findForUpdateById(accountId).map(this::reread);
	}

	@Override
	public Optional<Account> lock(UUID cohortId, UUID studentId) {
		return repository.findForUpdateByCohortIdAndStudentId(cohortId, studentId).map(this::reread);
	}

	private Account reread(Account locked) {
		entityManager.refresh(locked);
		return locked;
	}
}
