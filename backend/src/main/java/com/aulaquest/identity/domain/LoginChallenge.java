package com.aulaquest.identity.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.platform.spi.tenant.GlobalEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Un login que ya pasó la clave y espera el código que se mandó por correo. Su id es lo que el
 * cliente presenta junto con el código; el código queda guardado como hash con clave
 * ({@link KeyedHasher}): seis dígitos con un hash sin clave se recuperan probando el millón.
 */
@Entity
@GlobalEntity("Se busca por su id, que es todo lo que trae el pedido que manda el código.")
@Table(name = "identity_login_challenge")
public class LoginChallenge {

	public static final Duration CODE_TTL = Duration.ofMinutes(5);
	/** Con cinco códigos equivocados el desafío muere: hay que volver a entrar con la clave. */
	static final int MAX_FAILED_ATTEMPTS = 5;

	private static final SecureRandom RANDOM = new SecureRandom();

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "account_id", nullable = false, updatable = false)
	private UUID accountId;

	@Column(name = "code_hash", nullable = false)
	private String codeHash;

	@Column(name = "failed_attempts", nullable = false)
	private int failedAttempts;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	@Column(name = "consumed_at")
	private Instant consumedAt;

	/** La de la clave con la que se pidió. */
	@Column(name = "password_fingerprint")
	private String passwordFingerprint;

	protected LoginChallenge() {
	}

	public LoginChallenge(UUID organizationId, UUID accountId, String code, KeyedHasher hasher, Instant now) {
		this.organizationId = organizationId;
		this.accountId = accountId;
		this.createdAt = now;
		renew(code, hasher, now);
	}

	public LoginChallenge boundTo(String fingerprint) {
		this.passwordFingerprint = fingerprint;
		return this;
	}

	public String passwordFingerprint() {
		return passwordFingerprint;
	}

	/** Seis dígitos al azar. */
	public static String newCode() {
		return String.format("%06d", RANDOM.nextInt(1_000_000));
	}

	/**
	 * El código tal como lo escribió la persona, sin los espacios o guiones que haya puesto en el
	 * medio. Vacío si no son seis dígitos: eso ni siquiera cuenta como intento.
	 */
	public static Optional<String> tidy(String typed) {
		String digits = typed == null ? "" : typed.replaceAll("[\\s-]", "");
		return digits.matches("\\d{6}") ? Optional.of(digits) : Optional.empty();
	}

	public boolean isOpen(Instant now) {
		return consumedAt == null && now.isBefore(expiresAt) && failedAttempts < MAX_FAILED_ATTEMPTS;
	}

	/**
	 * Prueba un código contra un desafío abierto. Si es el correcto, el desafío queda usado; si no,
	 * se anota el error.
	 */
	public boolean redeem(String code, KeyedHasher hasher, Instant now) {
		if (!isOpen(now)) {
			return false;
		}
		if (!MessageDigest.isEqual(hasher.hash(code).getBytes(StandardCharsets.UTF_8),
				codeHash.getBytes(StandardCharsets.UTF_8))) {
			failedAttempts++;
			return false;
		}
		consumedAt = now;
		return true;
	}

	/** Cambia el código por uno nuevo, que vale desde ahora. El anterior deja de servir. */
	public void renew(String code, KeyedHasher hasher, Instant now) {
		this.codeHash = hasher.hash(code);
		this.expiresAt = now.plus(CODE_TTL);
	}

	/**
	 * La cuenta ya gastó los códigos equivocados que tenía en la hora: este desafío muere aunque le
	 * queden intentos propios.
	 */
	public void exhaust() {
		failedAttempts = MAX_FAILED_ATTEMPTS;
	}

	public UUID id() {
		return id;
	}

	public UUID organizationId() {
		return organizationId;
	}

	public UUID accountId() {
		return accountId;
	}

	public Instant expiresAt() {
		return expiresAt;
	}
}
