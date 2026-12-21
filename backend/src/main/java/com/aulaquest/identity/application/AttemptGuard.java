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
import com.aulaquest.identity.domain.port.RowLocks;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Frena a quien intenta demasiadas veces. Cada intento se anota en su propia transacción, antes de
 * hacer lo que se intenta: así queda contado aunque lo que sigue falle.
 *
 * <p>La ventana y el bloqueo se deciden con la hora de después de bloquear el contador: si el intento
 * esperó la fila mientras terminaba un bloqueo, ya no está bloqueado ({@code carrera-sin-bloqueo}).
 */
@Service
public class AttemptGuard {

	private final AttemptCounters counters;
	private final RowLocks locks;
	private final KeyedHasher hasher;
	private final Clock clock;
	private final TransactionTemplate write;

	public AttemptGuard(AttemptCounters counters, RowLocks locks, KeyedHasher hasher, Clock clock,
			PlatformTransactionManager transactions) {
		this.counters = counters;
		this.locks = locks;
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
		registerSafely(organizationId, limit, email).ifPresent(left -> {
			// Hacia arriba: decirle "0 segundos" a quien todavía está bloqueado lo haría fallar de nuevo.
			long seconds = Math.max(1, left.plusMillis(999).toSeconds());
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
		return registerSafely(organizationId, limit, key).isPresent();
	}

	/** @return vacío si puede seguir; si no, cuánto le falta, contado desde la hora de después del bloqueo */
	private Optional<Duration> registerSafely(UUID organizationId, AttemptLimit limit, String key) {
		String keyHash = hasher.hash(keyOf(key));
		try {
			return register(organizationId, limit, keyHash);
		} catch (DataIntegrityViolationException e) {
			// Dos primeros intentos a la vez: el otro pedido creó el contador. Ahora existe y se bloquea.
			return register(organizationId, limit, keyHash);
		}
	}

	private Optional<Duration> register(UUID organizationId, AttemptLimit limit, String keyHash) {
		return write.execute(tx -> {
			Optional<AttemptCounter> locked = locks.lockCounter(organizationId, limit, keyHash);
			Instant now = clock.instant();
			AttemptCounter counter = locked.orElseGet(() -> new AttemptCounter(organizationId, limit, keyHash, now));
			Optional<Instant> until = counter.register(now);
			counters.save(counter);
			return until.map(lockedUntil -> Duration.between(now, lockedUntil));
		});
	}

	/** Lo que intentaba le salió bien: la cuenta vuelve a cero. */
	public void succeeded(UUID organizationId, AttemptLimit limit, String email) {
		write.executeWithoutResult(tx -> locks.lockCounter(organizationId, limit, hasher.hash(keyOf(email)))
				.ifPresent(counter -> counter.clear(clock.instant())));
	}

	private static String keyOf(String email) {
		return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
	}
}
