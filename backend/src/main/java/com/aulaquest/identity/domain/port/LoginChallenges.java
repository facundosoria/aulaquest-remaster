package com.aulaquest.identity.domain.port;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.LoginChallenge;

public interface LoginChallenges {

	LoginChallenge save(LoginChallenge challenge);

	Optional<LoginChallenge> findById(UUID id);

	/** Un login nuevo deja sin efecto los desafíos anteriores de la cuenta. */
	int deleteByAccountId(UUID accountId);

	int deleteExpiredBefore(Instant now);
}
