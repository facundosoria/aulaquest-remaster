package com.aulaquest.identity.application;

import java.util.UUID;
import java.util.stream.Stream;

import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.AccountManagementPolicy;
import com.aulaquest.identity.domain.port.Accounts;
import com.aulaquest.identity.domain.port.RowLocks;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.stereotype.Component;

/**
 * Quién puede actuar sobre quién. Con {@link #lock}, las dos cuentas quedan tomadas hasta el final: quien hace algo
 * sigue activo y con su rol mientras lo hace, así que después de cada cambio queda al menos él. Por eso la
 * organización no se queda sin un administrador activo, aunque dos pedidos se crucen.
 */
@Component
class ManagedAccounts {

	private final Accounts accounts;
	private final RowLocks locks;

	ManagedAccounts(Accounts accounts, RowLocks locks) {
		this.accounts = accounts;
		this.locks = locks;
	}

	/** Sin bloqueo: para rechazar antes de pedir o gastar nada. Lo que vale lo decide {@link #lock}. */
	Account find(AuthenticatedUser actor, UUID targetId) {
		requireNotSelf(actor, targetId);
		Account target = accounts.findById(targetId).orElseThrow(ManagedAccounts::noSuchAccount);
		Account self = accounts.findById(actor.accountId()).orElseThrow(ManagedAccounts::closed);
		AccountManagementPolicy.requireMayManage(self.role(), target.role());
		return target;
	}

	/** Dentro de la transacción de quien llama. Se toman en orden de id, así dos pedidos cruzados no se traban. */
	Account lock(AuthenticatedUser actor, UUID targetId) {
		requireNotSelf(actor, targetId);
		Stream.of(actor.accountId(), targetId).sorted((a, b) -> a.toString().compareTo(b.toString()))
				.forEach(locks::lockAccount);
		// Ya están tomadas y releídas: esto las devuelve sin volver a esperar.
		Account self = accounts.findById(actor.accountId()).filter(account -> account.status().canSignIn())
				.orElseThrow(ManagedAccounts::closed);
		Account target = accounts.findById(targetId).orElseThrow(ManagedAccounts::noSuchAccount);
		AccountManagementPolicy.requireMayManage(self.role(), target.role());
		return target;
	}

	private static void requireNotSelf(AuthenticatedUser actor, UUID targetId) {
		if (actor.accountId().equals(targetId)) {
			throw new ProblemException(ProblemType.CONFLICT, "No podés hacer esto con tu propia cuenta.");
		}
	}

	private static ProblemException noSuchAccount() {
		return new ProblemException(ProblemType.NOT_FOUND, "No existe esa cuenta.");
	}

	private static ProblemException closed() {
		return new ProblemException(ProblemType.SESSION_CLOSED, "La sesión se cerró. Volvé a entrar.");
	}
}
