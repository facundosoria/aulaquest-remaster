package com.aulaquest.identity.application;

import java.time.Clock;

import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.AccountChange;
import com.aulaquest.identity.domain.port.AccountChanges;
import com.aulaquest.identity.domain.port.RowLocks;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Corregir el nombre propio, y nada más: el correo, el rol y el estado no se tocan desde acá. */
@Service
public class OwnNameService {

	private final RowLocks locks;
	private final AccountChanges changes;
	private final Clock clock;

	public OwnNameService(RowLocks locks, AccountChanges changes, Clock clock) {
		this.locks = locks;
		this.changes = changes;
		this.clock = clock;
	}

	@Transactional
	public AccountView rename(AuthenticatedUser user, String firstNames, String lastNames) {
		// La cuenta se toma: una suspensión o un cambio de rol a la vez no chocan por la versión.
		Account account = locks.lockAccount(user.accountId())
				.orElseThrow(() -> new ProblemException(ProblemType.SESSION_CLOSED, "La sesión se cerró. Volvé a entrar."));
		String before = fullName(account);
		account.rename(firstNames, lastNames);
		if (!fullName(account).equals(before)) {
			changes.save(new AccountChange(account.id(), account.id(), AccountChange.Action.NAME_CHANGED, before,
					fullName(account), clock.instant()));
		}
		return AccountView.of(account);
	}

	private static String fullName(Account account) {
		return account.firstNames() + " " + account.lastNames();
	}
}
