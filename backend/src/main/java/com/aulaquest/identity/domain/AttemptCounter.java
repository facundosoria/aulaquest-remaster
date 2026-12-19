package com.aulaquest.identity.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.platform.spi.tenant.GlobalEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * La cuenta de intentos de una cosa (entrar, pedir un código) hecha por alguien. Cuando se pasa
 * del límite queda frenado: hasta que termine la ventana o, al entrar, cada vez por más tiempo.
 *
 * <p>Se cuenta por la clave que mandó quien intenta (el email), exista o no una cuenta con ella: si
 * solo se contara para las cuentas que existen, el bloqueo delataría cuáles son. Por eso de la clave
 * se guarda el hash con clave ({@link KeyedHasher}): no hay emails de gente sin cuenta en la base, y
 * con una lista de emails no se sabe cuáles intentaron.
 */
@Entity
@GlobalEntity("Se cuenta antes de saber si la cuenta existe, y se purga entera sin mirar la organización.")
@Table(name = "identity_attempt_counter")
public class AttemptCounter {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Version
	private Integer version;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false)
	private AttemptLimit bucket;

	@Column(name = "key_hash", nullable = false, updatable = false)
	private String keyHash;

	@Column(name = "window_started_at")
	private Instant windowStartedAt;

	@Column(nullable = false)
	private int attempts;

	@Column(nullable = false)
	private int strikes;

	@Column(name = "last_strike_at")
	private Instant lastStrikeAt;

	@Column(name = "locked_until")
	private Instant lockedUntil;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected AttemptCounter() {
	}

	/** @param keyHash el hash con clave ({@link KeyedHasher}) de por quién se cuenta */
	public AttemptCounter(UUID organizationId, AttemptLimit bucket, String keyHash, Instant now) {
		this.organizationId = organizationId;
		this.bucket = bucket;
		this.keyHash = keyHash;
		this.updatedAt = now;
	}

	/**
	 * Anota un intento.
	 *
	 * @return vacío si el intento puede seguir; si no, hasta cuándo queda bloqueado
	 */
	public Optional<Instant> register(Instant now) {
		updatedAt = now;
		if (lockedUntil != null && now.isBefore(lockedUntil)) {
			return Optional.of(lockedUntil);
		}
		if (windowStartedAt == null || !now.isBefore(windowStartedAt.plus(bucket.window()))) {
			windowStartedAt = now;
			attempts = 0;
		}
		attempts++;
		if (attempts <= bucket.max()) {
			return Optional.empty();
		}
		if (!bucket.progressiveLock()) {
			return Optional.of(windowStartedAt.plus(bucket.window()));
		}
		if (lastStrikeAt != null && !now.isBefore(lastStrikeAt.plus(AttemptLimit.STRIKES_FORGOTTEN_AFTER))) {
			strikes = 0;
		}
		strikes++;
		lastStrikeAt = now;
		lockedUntil = now.plus(lockFor(strikes));
		windowStartedAt = null;
		attempts = 0;
		return Optional.of(lockedUntil);
	}

	/** Lo que hizo estaba bien (entró con la clave correcta): vuelve a empezar de cero. */
	public void clear(Instant now) {
		updatedAt = now;
		windowStartedAt = null;
		attempts = 0;
		strikes = 0;
		lastStrikeAt = null;
		lockedUntil = null;
	}

	/** 30 s, 1 min, 2 min... hasta 15 min. */
	static Duration lockFor(int strikes) {
		Duration lock = AttemptLimit.FIRST_LOCK;
		for (int i = 1; i < strikes && lock.compareTo(AttemptLimit.LONGEST_LOCK) < 0; i++) {
			lock = lock.multipliedBy(2);
		}
		return lock.compareTo(AttemptLimit.LONGEST_LOCK) > 0 ? AttemptLimit.LONGEST_LOCK : lock;
	}
}
