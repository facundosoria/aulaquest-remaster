package com.aulaquest.identity.application;

import java.time.Instant;

import com.aulaquest.identity.domain.AttemptLimit;
import com.aulaquest.identity.domain.port.AttemptCounters;
import com.aulaquest.identity.domain.port.LoginChallenges;
import com.aulaquest.identity.domain.port.OneTimeTokens;
import com.aulaquest.identity.domain.port.Sessions;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Borra lo que ya venció. Nada de esto se usa después de vencer (cada lectura mira la fecha): es
 * solo para que las tablas no crezcan para siempre. En el sistema viejo lo hacía Redis solo.
 */
@Service
public class IdentityHousekeeping {

	private final Sessions sessions;
	private final LoginChallenges challenges;
	private final OneTimeTokens tokens;
	private final AttemptCounters counters;

	public IdentityHousekeeping(Sessions sessions, LoginChallenges challenges, OneTimeTokens tokens,
			AttemptCounters counters) {
		this.sessions = sessions;
		this.challenges = challenges;
		this.tokens = tokens;
		this.counters = counters;
	}

	/** @return cuántas filas se borraron */
	@Transactional
	public int purge(Instant now) {
		return sessions.deleteExpiredBefore(now)
				+ challenges.deleteExpiredBefore(now)
				+ tokens.deleteExpiredBefore(now)
				// Un contador sin tocar en ese tiempo ya olvidó sus bloqueos: es igual a uno nuevo.
				+ counters.deleteUntouchedSince(now.minus(AttemptLimit.STRIKES_FORGOTTEN_AFTER));
	}
}
