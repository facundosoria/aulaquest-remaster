package com.aulaquest.economy.domain.port;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.economy.domain.Account;
import com.aulaquest.economy.domain.AccountStatus;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;

/** Las cuentas de la organización del hilo. */
public interface Accounts {

	/** Guarda ya, para que dos aperturas a la vez de la misma cuenta choquen acá contra el índice único. */
	Account saveAndFlush(Account account);

	Optional<Account> findByCohortIdAndStudentId(UUID cohortId, UUID studentId);

	/**
	 * Lo que ve otro módulo de la cuenta, sin cargarla: una cuenta cargada en la transacción de quien
	 * llama no se relee sola ({@link AccountLocks} sí la relee al bloquearla, como segunda barrera).
	 */
	@Query("select a.cohortId as cohortId, a.studentId as studentId, a.balance as balance, a.lives as lives,"
			+ " a.reservedLives as reservedLives, a.status as status from EconomyAccount a"
			+ " where a.cohortId = :cohortId and a.studentId = :studentId")
	Optional<AccountSnapshot> findSnapshotByCohortIdAndStudentId(UUID cohortId, UUID studentId);

	/** Una cuenta leída sin cargarla. */
	interface AccountSnapshot {

		UUID getCohortId();

		UUID getStudentId();

		BigDecimal getBalance();

		int getLives();

		int getReservedLives();

		AccountStatus getStatus();
	}

	/**
	 * Solo el estado, sin cargar la cuenta: quien asegura una cuenta lo pregunta en la transacción de
	 * quien llama, y una cuenta cargada ahí no vería lo que confirme después la transacción propia.
	 */
	@Query("select a.status from EconomyAccount a where a.cohortId = :cohortId and a.studentId = :studentId")
	Optional<AccountStatus> findStatusByCohortIdAndStudentId(UUID cohortId, UUID studentId);

	Page<Account> findByCohortId(UUID cohortId, Pageable pageable);

	/** Solo el id: el {@code Ledger} la carga al bloquearla. */
	@Query("select a.id from EconomyAccount a where a.cohortId = :cohortId and a.studentId = :studentId")
	Optional<UUID> findIdByCohortIdAndStudentId(UUID cohortId, UUID studentId);

	/** La cohorte de una cuenta, sin cargarla. */
	@Query("select a.cohortId from EconomyAccount a where a.id = :id")
	Optional<UUID> findCohortIdById(UUID id);

	/** Las cuentas de esos alumnos en la cohorte, sin cargarlas: el {@code Ledger} las bloquea después. */
	@Query("select a.id as id, a.studentId as studentId from EconomyAccount a"
			+ " where a.cohortId = :cohortId and a.studentId in :studentIds")
	List<AccountKey> findKeysByCohortIdAndStudentIdIn(UUID cohortId, Collection<UUID> studentIds);

	/** De qué alumno es cada cuenta, sin cargarlas. */
	@Query("select a.id as id, a.studentId as studentId from EconomyAccount a where a.id in :ids")
	List<AccountKey> findKeysByIdIn(Collection<UUID> ids);

	/** El id de una cuenta y su alumno. */
	interface AccountKey {

		UUID getId();

		UUID getStudentId();
	}

	@Query("select a.id from EconomyAccount a where a.cohortId = :cohortId")
	List<UUID> findIdsByCohortId(UUID cohortId);

	/** Las cohortes con alguna cuenta en otro estado que ese. */
	@Query("select distinct a.cohortId from EconomyAccount a where a.status <> :status")
	List<UUID> findCohortIdsWithStatusNot(AccountStatus status);

	/** Una tanda de las cuentas de la cohorte en ese estado, en orden de id y después de {@code after}. */
	@Query("select a.id as id, a.studentId as studentId from EconomyAccount a"
			+ " where a.cohortId = :cohortId and a.status = :status and a.id > :after order by a.id")
	List<AccountKey> findKeysByCohortIdAndStatusAfter(UUID cohortId, AccountStatus status, UUID after, Limit limit);
}
