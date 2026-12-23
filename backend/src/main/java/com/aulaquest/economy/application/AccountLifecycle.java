package com.aulaquest.economy.application;

import java.util.UUID;

import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.economy.domain.Account;
import com.aulaquest.economy.domain.AccountStatus;
import com.aulaquest.economy.domain.port.Accounts;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lo que le pasa a las cuentas cuando cambia una inscripción o una cohorte en {@code courses}. Lo
 * llaman los oyentes después del commit, dentro de la organización del evento, y el repaso diario
 * ({@link AccountSweep}), que recupera los avisos perdidos; cada llamada es su
 * propia transacción ({@code REQUIRES_NEW}: un oyente posterior al commit todavía tiene la transacción
 * del evento atada al hilo, y unirse a ella no guardaría nada). Todo es idempotente: el mismo evento
 * dos veces no cambia nada.
 */
@Service
public class AccountLifecycle {

	private final AccountOpener opener;
	private final Accounts accounts;
	private final Ledger ledger;
	private final CohortMemberships memberships;

	public AccountLifecycle(AccountOpener opener, Accounts accounts, Ledger ledger, CohortMemberships memberships) {
		this.opener = opener;
		this.accounts = accounts;
		this.ledger = ledger;
		this.memberships = memberships;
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

	/**
	 * Lo mismo para quien no recibió el aviso: cierra solo una cuenta abierta de quien {@code courses} dice que
	 * no cursa. Pregunta con la cuenta ya bloqueada: una reinscripción confirmada antes se ve; el aviso de una
	 * que confirme después espera este bloqueo y la reabre ({@link AccountOpener#ensureOnEnrollment}). No
	 * bloquea nada de {@code courses}, así que no puede trabarse con quien sí lo hace. Si la pregunta falla,
	 * no se cierra nada.
	 *
	 * @return si la cerró
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public boolean closeIfNotStudying(UUID cohortId, UUID studentId) {
		return ledger.lockIfPresent(cohortId, studentId)
				.filter(Account::isOpen)
				.filter(account -> !memberships.isValidatedStudent(cohortId, studentId))
				.map(account -> ledger.close(account, AccountStatus.UNENROLLED))
				.orElse(false);
	}

	/**
	 * La cohorte se archivó: todas sus cuentas quedan cerradas para siempre, bloqueadas en orden de id.
	 *
	 * @return cuántas cambiaron
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public int archived(UUID cohortId) {
		return (int) ledger.lockAll(accounts.findIdsByCohortId(cohortId)).values().stream()
				.filter(account -> ledger.close(account, AccountStatus.ARCHIVED)).count();
	}
}
