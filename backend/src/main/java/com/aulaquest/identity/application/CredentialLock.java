package com.aulaquest.identity.application;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.AccountStatus;
import com.aulaquest.identity.domain.SecretToken;
import com.aulaquest.identity.domain.port.RowLocks;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.springframework.stereotype.Component;

/**
 * El único paso entre comparar una clave y hacer algo en nombre de quien la escribió. La clave se compara sin
 * bloquear, porque BCrypt es lento; acá se toma la cuenta, se la relee y se rechaza si la clave ya no es la que se
 * comparó. Todo lo que cambia una clave tiene la cuenta tomada: o confirma antes y se lo ve, o espera y cierra lo que
 * se haya abierto.
 */
@Component
class CredentialLock {

	private final RowLocks locks;

	CredentialLock(RowLocks locks) {
		this.locks = locks;
	}

	/**
	 * La huella de la clave que la cuenta tenía al leerla. Se toma antes de cualquier bloqueo: releer la cuenta cambia
	 * la misma instancia.
	 */
	static String fingerprintOf(Account account) {
		return SecretToken.hash(account.passwordHash());
	}

	/** La cuenta tomada hasta el final, solo si su clave sigue siendo la de esa huella. */
	Optional<Account> lock(UUID accountId, String fingerprint) {
		return locks.lockAccount(accountId)
				.filter(account -> account.passwordHash() != null && fingerprintOf(account).equals(fingerprint));
	}

	/** Para entrar: además de la clave, la cuenta tiene que poder hacerlo ahora. */
	Account lockToSignIn(UUID accountId, String fingerprint) {
		Account account = lock(accountId, fingerprint).orElseThrow(CredentialLock::wrongCredentials);
		if (account.status() == AccountStatus.SUSPENDED) {
			throw suspended();
		}
		if (!account.status().canSignIn()) {
			throw wrongCredentials();
		}
		return account;
	}

	static ProblemException wrongCredentials() {
		return new ProblemException(ProblemType.INVALID_CREDENTIALS, "El email o la contraseña no son correctos.");
	}

	static ProblemException suspended() {
		return new ProblemException(ProblemType.ACCOUNT_SUSPENDED, "La cuenta está suspendida.");
	}
}
