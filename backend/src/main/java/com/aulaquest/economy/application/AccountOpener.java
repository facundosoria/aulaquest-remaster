package com.aulaquest.economy.application;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.courses.spi.CohortDirectory;
import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.economy.domain.Account;
import com.aulaquest.economy.domain.AccountStatus;
import com.aulaquest.economy.domain.port.Accounts;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * El único que abre o reabre una cuenta. Lo llaman el oyente de {@code StudentEnrolled}, cada
 * movimiento del {@code spi} antes de pasar por el {@code Ledger}, y {@code GET /accounts/me}: así un
 * aviso de {@code courses} que se perdió (no hay reintento entre módulos, {@code PLAN.md} §5) se corrige
 * la primera vez que se usa la cuenta.
 *
 * <p>Si la cuenta existe y está abierta o archivada, no hace nada. Si no existe, o está cerrada por
 * retiro, pregunta a {@code courses} si el alumno cursa y la cohorte no está archivada; si sí, la abre
 * (con las vidas iniciales de {@code PAR-12}) o la reabre, en una transacción propia
 * ({@code REQUIRES_NEW}) que confirma antes de volver: el {@code Ledger} de quien llama la ve al
 * bloquearla. Si otra la creó a la vez, pierde contra el único {@code (cohort_id, student_id)} y la
 * cuenta igual existe. Nunca cierra: cerrar es de los oyentes.
 *
 * <p>Toma una segunda conexión mientras la de quien llama sigue tomada; pasa una vez por alumno y
 * cohorte.
 */
@Component
public class AccountOpener {

	private final Accounts accounts;
	private final CohortMemberships memberships;
	private final CohortDirectory directory;
	private final Ledger ledger;
	private final LivesParameters lives;
	private final TransactionTemplate ownTransaction;

	AccountOpener(Accounts accounts, CohortMemberships memberships, CohortDirectory directory, Ledger ledger,
			LivesParameters lives, PlatformTransactionManager transactions) {
		this.accounts = accounts;
		this.memberships = memberships;
		this.directory = directory;
		this.ledger = ledger;
		this.lives = lives;
		this.ownTransaction = new TransactionTemplate(transactions);
		this.ownTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
	}

	/**
	 * @param enrollmentId la inscripción que la abre, si se conoce (el evento la trae; el primer uso no)
	 * @return si el alumno tiene cuenta en la cohorte, abierta o cerrada
	 */
	public boolean ensure(UUID cohortId, UUID studentId, UUID enrollmentId) {
		if (TenantScope.current().isEmpty()) {
			throw new IllegalStateException("Sin organización en el hilo no se asegura una cuenta");
		}
		Optional<AccountStatus> status = accounts.findStatusByCohortIdAndStudentId(cohortId, studentId);
		if (status.isPresent() && status.get() != AccountStatus.UNENROLLED) {
			return true;
		}
		if (!studies(cohortId, studentId)) {
			return status.isPresent();
		}
		try {
			ownTransaction.executeWithoutResult(tx -> openOrReopen(cohortId, studentId, enrollmentId));
		} catch (DataIntegrityViolationException openedByAnother) {
			// La abrió otro a la vez: ya existe, y el que llama la lee al bloquearla.
		}
		return true;
	}

	/** Cursa: inscripción validada y sin retirar, en una cohorte que no está archivada. */
	private boolean studies(UUID cohortId, UUID studentId) {
		return memberships.isValidatedStudent(cohortId, studentId) && directory.find(cohortId)
				.filter(cohort -> cohort.status() != CohortStatus.ARCHIVED).isPresent();
	}

	private void openOrReopen(UUID cohortId, UUID studentId, UUID enrollmentId) {
		Optional<Account> locked = accounts.findForUpdateByCohortIdAndStudentId(cohortId, studentId);
		if (locked.isEmpty()) {
			ledger.open(cohortId, studentId, enrollmentId, lives.current().initial());
		} else if (locked.get().status() == AccountStatus.UNENROLLED) {
			ledger.reopen(locked.get(), enrollmentId);
		}
	}
}
