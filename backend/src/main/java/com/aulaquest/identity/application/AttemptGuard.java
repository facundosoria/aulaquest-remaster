package com.aulaquest.identity.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.AttemptCounter;
import com.aulaquest.identity.domain.AttemptLimit;
import com.aulaquest.identity.domain.KeyedHasher;
import com.aulaquest.identity.domain.port.AttemptCounters;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Frena a quien intenta demasiadas veces. Cada intento se anota en su propia transacción, antes de
 * hacer lo que se intenta: así queda contado aunque lo que sigue falle.
 */
@Service
public class AttemptGuard {

	private final AttemptCounters counters;
	private final KeyedHasher hasher;
	private final Clock clock;
	private final TransactionTemplate write;

	public AttemptGuard(AttemptCounters counters, KeyedHasher hasher, Clock clock,
			PlatformTransactionManager transactions) {
		this.counters = counters;
		this.hasher = hasher;
		this.clock = clock;
		this.write = new TransactionTemplate(transactions);
	}

	/**
	 * Anota un intento de {@code email} y lanza {@code too-many-attempts} si ya no puede seguir.
	 *
	 * @param email por quién se cuenta; no hace falta que exista una cuenta con ese email
	 */
	public void attempt(UUID organizationId, AttemptLimit limit, String email) {
		Instant now = clock.instant();
		registerSafely(organizationId, limit, email, now).ifPresent(until -> {
			// Hacia arriba: decirle "0 segundos" a quien todavía está bloqueado lo haría fallar de nuevo.
			long seconds = Math.max(1, Duration.between(now, until).plusMillis(999).toSeconds());
			throw new ProblemException(ProblemType.TOO_MANY_ATTEMPTS,
					"Demasiados intentos. Probá de nuevo en un rato.", Map.of("retryAfterSeconds", seconds));
		});
	}

	/**
	 * Anota un intento sin lanzar nada.
	 *
	 * @return si con este se pasó del límite
	 */
	public boolean exceeded(UUID organizationId, AttemptLimit limit, String key) {
		return registerSafely(organizationId, limit, key, clock.instant()).isPresent();
	}

	private Optional<Instant> registerSafely(UUID organizationId, AttemptLimit limit, String key, Instant now) {
		String keyHash = hasher.hash(keyOf(key));
		try {
			return register(organizationId, limit, keyHash, now);
		} catch (DataIntegrityViolationException e) {
			// Dos primeros intentos a la vez: el otro pedido creó el contador. Ahora existe y se bloquea.
			return register(organizationId, limit, keyHash, now);
		}
	}

	private Optional<Instant> register(UUID organizationId, AttemptLimit limit, String keyHash, Instant now) {
		return write.execute(tx -> {
			AttemptCounter counter = counters.findForUpdate(organizationId, limit, keyHash)
					.orElseGet(() -> new AttemptCounter(organizationId, limit, keyHash, now));
			Optional<Instant> locked = counter.register(now);
			counters.save(counter);
			return locked;
		});
	}

	/** Lo que intentaba le salió bien: la cuenta vuelve a cero. */
	public void succeeded(UUID organizationId, AttemptLimit limit, String email) {
		Instant now = clock.instant();
		write.executeWithoutResult(tx ->
				counters.findForUpdate(organizationId, limit, hasher.hash(keyOf(email)))
						.ifPresent(counter -> counter.clear(now)));
	}

	private static String keyOf(String email) {
		return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
	}
}
