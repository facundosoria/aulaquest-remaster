package com.aulaquest.economy.application;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.economy.domain.AccountStatus;
import com.aulaquest.economy.domain.port.Accounts;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
 * <p>Si la cuenta existe y está archivada, no hace nada; si está abierta, tampoco, salvo desde el aviso de
 * inscripción, que la vuelve a mirar bloqueada ({@link #ensureOnEnrollment}). Si no existe, o está cerrada por
 * retiro, pregunta a {@code courses} si el alumno cursa con {@code CohortMemberships.confirmStudying},
 * que deja la cohorte bloqueada para compartir hasta el final de la transacción de quien llama: un
 * retiro o un archivo que estaba en curso termina antes de la respuesta, y uno que empieza después
 * espera a que la cuenta exista (y su oyente la cierra). Si cursa:
 * <ul>
 *   <li>la cuenta que no existe se abre (con las vidas iniciales de {@code PAR-12}) en una transacción
 *       propia ({@code REQUIRES_NEW}) que confirma antes de volver: el {@code Ledger} de quien llama la
 *       ve al bloquearla. Si otra la creó a la vez, pierde contra el único {@code (cohort_id, student_id)}
 *       y la cuenta igual existe;</li>
 *   <li>la cerrada por retiro se reabre en la transacción de quien llama, que puede tener ya bloqueada
 *       esa cuenta (liberar una reserva y después mover): en una transacción propia se esperaría a sí
 *       misma.</li>
 * </ul>
 * Nunca cierra: cerrar es de los oyentes y del repaso diario ({@link AccountSweep}). La transacción de quien
 * llama tiene que poder escribir.
 *
 * <p>Abrir toma una segunda conexión mientras la de quien llama sigue tomada; pasa una vez por alumno y
 * cohorte. El oyente de {@code StudentEnrolled} corre después del commit, con la conexión del pedido todavía
 * tomada: por eso usa {@link #ensureOnEnrollment}, que hace todo en una sola transacción propia. Ningún
 * camino puede tomar más de dos conexiones a la vez: de eso depende el tamaño del pool
 * ({@code application.yml}; {@code PLAN.md} §11 n.º 220).
 */
@Component
public class AccountOpener {

	/** El único de la cuenta por cohorte y alumno, con el nombre que le da la migración. */
	private static final String ACCOUNT_CONSTRAINT = "economy_account_key";
	private static final Logger log = LoggerFactory.getLogger(AccountOpener.class);

	private final Accounts accounts;
	private final CohortMemberships memberships;
	private final Ledger ledger;
	private final LivesParameters lives;
	private final TransactionTemplate ownTransaction;

	AccountOpener(Accounts accounts, CohortMemberships memberships, Ledger ledger, LivesParameters lives,
			PlatformTransactionManager transactions) {
		this.accounts = accounts;
		this.memberships = memberships;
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
		return ensure(cohortId, studentId, enrollmentId, true);
	}

	/**
	 * Lo mismo para quien no tiene una transacción que sirva (el oyente de la inscripción): pregunta, bloquea y
	 * escribe en una sola transacción propia, sin otra adentro. Si otro abrió la cuenta a la vez, esta pierde
	 * contra el único, se deshace entera y la cuenta igual existe.
	 *
	 * <p>Con la cuenta abierta también la bloquea y la vuelve a mirar: si el repaso diario la está cerrando
	 * porque se perdió el retiro anterior, espera y la reabre.
	 */
	void ensureOnEnrollment(UUID cohortId, UUID studentId, UUID enrollmentId) {
		try {
			ownTransaction.executeWithoutResult(tx -> ensure(cohortId, studentId, enrollmentId, false));
		} catch (DataIntegrityViolationException openedByAnother) {
			// La abrió otro a la vez: ya existe.
			requireAccountTaken(openedByAnother, cohortId, studentId);
		}
	}

	private boolean ensure(UUID cohortId, UUID studentId, UUID enrollmentId, boolean openInOwnTransaction) {
		if (TenantScope.current().isEmpty()) {
			throw new IllegalStateException("Sin organización en el hilo no se asegura una cuenta");
		}
		Optional<AccountStatus> status = accounts.findStatusByCohortIdAndStudentId(cohortId, studentId);
		// Desde el aviso de inscripción una abierta se vuelve a mirar bloqueada: el repaso puede estar cerrándola.
		boolean recheck = !openInOwnTransaction && status.filter(AccountStatus.OPEN::equals).isPresent();
		if (status.isPresent() && status.get() != AccountStatus.UNENROLLED && !recheck) {
			return true;
		}
		if (!memberships.confirmStudying(cohortId, studentId)) {
			return status.isPresent();
		}
		if (status.isEmpty()) {
			if (!openInOwnTransaction) {
				ledger.open(cohortId, studentId, enrollmentId, lives.current().initial());
				return true;
			}
			try {
				ownTransaction.executeWithoutResult(tx -> ledger.open(cohortId, studentId, enrollmentId,
						lives.current().initial()));
			} catch (DataIntegrityViolationException openedByAnother) {
				// La abrió otro a la vez: ya existe, y el que llama la lee al bloquearla.
				requireAccountTaken(openedByAnother, cohortId, studentId);
			}
			return true;
		}
		ledger.lockIfPresent(cohortId, studentId).ifPresent(account -> ledger.reopen(account, enrollmentId));
		return true;
	}

	/** Solo el choque contra el único de la cuenta quiere decir "ya existe": cualquier otro rechazo sigue. */
	private static void requireAccountTaken(DataIntegrityViolationException exception, UUID cohortId, UUID studentId) {
		if (!UniqueKeys.violated(exception, ACCOUNT_CONSTRAINT)) {
			log.warn("No se pudo abrir la cuenta de {} en la cohorte {}: la base la rechazó", studentId, cohortId);
			throw exception;
		}
	}
}
