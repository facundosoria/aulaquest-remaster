package com.aulaquest.economy.application;

import java.util.UUID;

import com.aulaquest.economy.domain.AccountStatus;
import com.aulaquest.economy.domain.port.Accounts;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lo que le pasa a las cuentas cuando cambia una inscripción o una cohorte en {@code courses}. Lo
 * llaman los oyentes después del commit, dentro de la organización del evento; cada llamada es su
 * propia transacción ({@code REQUIRES_NEW}: un oyente posterior al commit todavía tiene la transacción
 * del evento atada al hilo, y unirse a ella no guardaría nada). Todo es idempotente: el mismo evento
 * dos veces no cambia nada.
 */
@Service
public class AccountLifecycle {

	private final AccountOpener opener;
	private final Accounts accounts;
	private final Ledger ledger;

	public AccountLifecycle(AccountOpener opener, Accounts accounts, Ledger ledger) {
		this.opener = opener;
		this.accounts = accounts;
		this.ledger = ledger;
	}

	/**
	 * El alumno quedó validado: abre la cuenta, o reabre la cerrada por retiro. Sin {@code @Transactional}: la
	 * transacción propia es la de {@link AccountOpener}, una sola.
	 */
	public void enrolled(UUID cohortId, UUID studentId, UUID enrollmentId) {
		opener.ensureOnEnrollment(cohortId, studentId, enrollmentId);
	}

	/** Lo retiraron: la cuenta se cierra y libera sus vidas en juego. */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void unenrolled(UUID cohortId, UUID studentId) {
		ledger.lockIfPresent(cohortId, studentId).ifPresent(account -> ledger.close(account, AccountStatus.UNENROLLED));
	}

	/** La cohorte se archivó: todas sus cuentas quedan cerradas para siempre, bloqueadas en orden de id. */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void archived(UUID cohortId) {
		ledger.lockAll(accounts.findIdsByCohortId(cohortId))
				.values().forEach(account -> ledger.close(account, AccountStatus.ARCHIVED));
	}
}
