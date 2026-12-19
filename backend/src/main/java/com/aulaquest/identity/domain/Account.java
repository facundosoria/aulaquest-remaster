package com.aulaquest.identity.domain;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.TenantId;

/** Una persona dentro de una organización. La misma persona en dos organizaciones son dos cuentas. */
@Entity
@Table(name = "identity_account")
public class Account {

	private static final int MAX_NAME = 100;
	private static final int MAX_EMAIL = 255;

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Version
	private Integer version;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(nullable = false)
	private String email;

	@Column(name = "first_names", nullable = false)
	private String firstNames;

	@Column(name = "last_names", nullable = false)
	private String lastNames;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private Role role;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private AccountStatus status;

	@Column(name = "password_hash", nullable = false)
	private String passwordHash;

	@Column(name = "must_change_password", nullable = false)
	private boolean mustChangePassword;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "deactivated_at")
	private Instant deactivatedAt;

	protected Account() {
	}

	/** La organización no se pasa: es la del hilo, y la pone Hibernate al guardar. */
	public Account(String email, String firstNames, String lastNames, Role role, AccountStatus status,
			String passwordHash, boolean mustChangePassword, Instant now) {
		this.email = normalizeEmail(email);
		this.firstNames = requireName(firstNames, "Los nombres");
		this.lastNames = requireName(lastNames, "Los apellidos");
		this.role = role;
		this.status = status;
		this.passwordHash = passwordHash;
		this.mustChangePassword = mustChangePassword;
		this.createdAt = now;
	}

	/** El email se compara siempre así: sin espacios alrededor y en minúsculas. */
	public static String normalizeEmail(String email) {
		String normalized = email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
		// Con un espacio adentro el servidor de correo lo rechaza: esa cuenta nunca recibiría su código.
		if (normalized.isEmpty() || normalized.length() > MAX_EMAIL || normalized.indexOf('@') < 1
				|| normalized.chars().anyMatch(Character::isWhitespace)) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El email no es válido.");
		}
		return normalized;
	}

	public void activate() {
		become(role == Role.STUDENT && status == AccountStatus.PENDING_EMAIL
				? AccountStatus.PENDING_COURSE : AccountStatus.ACTIVE);
	}

	public void suspend() {
		become(AccountStatus.SUSPENDED);
	}

	public void deactivate(Instant now) {
		become(AccountStatus.DEACTIVATED);
		this.deactivatedAt = now;
	}

	/** Con una clave elegida por la persona se termina la obligación de cambiar la inicial. */
	public void changePassword(String newPasswordHash) {
		this.passwordHash = newPasswordHash;
		this.mustChangePassword = false;
	}

	private void become(AccountStatus next) {
		if (!status.canBecome(next)) {
			throw new ProblemException(ProblemType.CONFLICT, "La cuenta no puede pasar de " + status + " a " + next + ".");
		}
		this.status = next;
	}

	private static String requireName(String value, String what) {
		if (value == null || value.isBlank() || value.strip().length() > MAX_NAME) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					what + " son obligatorios y llevan hasta " + MAX_NAME + " caracteres.");
		}
		return value.strip();
	}

	public UUID id() {
		return id;
	}

	public UUID organizationId() {
		return organizationId;
	}

	public String email() {
		return email;
	}

	public String firstNames() {
		return firstNames;
	}

	public String lastNames() {
		return lastNames;
	}

	public Role role() {
		return role;
	}

	public AccountStatus status() {
		return status;
	}

	public String passwordHash() {
		return passwordHash;
	}

	public boolean mustChangePassword() {
		return mustChangePassword;
	}
}
