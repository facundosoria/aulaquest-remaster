package com.aulaquest.identity.application;

import com.aulaquest.identity.domain.Account;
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

	public OwnNameService(RowLocks locks) {
		this.locks = locks;
	}

	@Transactional
	public AccountView rename(AuthenticatedUser user, String firstNames, String lastNames) {
		// La cuenta se toma: una suspensión o un cambio de rol a la vez no chocan por la versión.
		Account account = locks.lockAccount(user.accountId())
				.orElseThrow(() -> new ProblemException(ProblemType.SESSION_CLOSED, "La sesión se cerró. Volvé a entrar."));
		account.rename(firstNames, lastNames);
		return AccountView.of(account);
	}
}
