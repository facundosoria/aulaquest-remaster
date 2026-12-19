package com.aulaquest.economy.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.economy.domain.rules.Coins;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;

/**
 * La cuenta de un alumno en una cohorte: su saldo y sus vidas, que son la suma de sus libros. Solo la
 * cambia {@code application.Ledger}, con la fila bloqueada; esta clase es la segunda barrera: nunca
 * queda negativa ni pasa el máximo (la tercera es la base).
 */
@Entity(name = "EconomyAccount")
@Table(name = "economy_account")
public class Account {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(name = "student_id", nullable = false, updatable = false)
	private UUID studentId;

	@Column(name = "enrollment_id")
	private UUID enrollmentId;

	@Column(nullable = false, precision = 12, scale = 2)
	private BigDecimal balance;

	@Column(nullable = false)
	private int lives;

	/** Vidas en juego en un intento: siguen siendo del alumno hasta que se pierden. */
	@Column(name = "reserved_lives", nullable = false)
	private int reservedLives;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private AccountStatus status;

	@Column(name = "closed_at")
	private Instant closedAt;

	/** Archivada cuando ya estaba cerrada por retiro: el alumno ya no la ve, como en el viejo. */
	@Column(name = "withdrawn_at_archive", nullable = false)
	private boolean withdrawnAtArchive;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Account() {
	}

	/** Una cuenta abierta, con 0 monedas y 0 vidas: las vidas iniciales llegan con su asiento. */
	public Account(UUID cohortId, UUID studentId, UUID enrollmentId, Instant now) {
		this.cohortId = Objects.requireNonNull(cohortId);
		this.studentId = Objects.requireNonNull(studentId);
		this.enrollmentId = enrollmentId;
		this.balance = BigDecimal.ZERO.setScale(Coins.SCALE);
		this.status = AccountStatus.OPEN;
		this.createdAt = Objects.requireNonNull(now);
		this.updatedAt = now;
	}

	/**
	 * Suma o resta monedas.
	 *
	 * @throws IllegalStateException si está cerrada, o si el saldo quedaría negativo o por encima del
	 *     máximo: el {@code Ledger} lo revisa antes y responde 409; llegar acá es un error de programación
	 */
	public BigDecimal moveCoins(BigDecimal amount, Instant now) {
		requireOpen();
		BigDecimal after = balance.add(amount);
		if (!Coins.isBalance(after)) {
			throw new IllegalStateException("El saldo quedaría en " + after.toPlainString() + ": va de 0 al máximo");
		}
		balance = after.setScale(Coins.SCALE);
		updatedAt = now;
		return balance;
	}

	/**
	 * Suma o resta vidas.
	 *
	 * @throws IllegalStateException si está cerrada o quedarían menos de 0
	 */
	public int moveLives(int quantity, Instant now) {
		requireOpen();
		int after = Math.addExact(lives, quantity);
		if (after < reservedLives) {
			throw new IllegalStateException("Las vidas quedarían en " + after + " con " + reservedLives + " en juego");
		}
		lives = after;
		updatedAt = now;
		return lives;
	}

	/** Pone una vida en juego. Las disponibles son las vidas menos las reservadas. */
	public void reserveLife(Instant now) {
		requireOpen();
		if (availableLives() < 1) {
			throw new IllegalStateException("No hay vidas disponibles para reservar");
		}
		reservedLives++;
		updatedAt = now;
	}

	/** Devuelve una vida en juego sin perderla. Vale también con la cuenta cerrada. */
	public void releaseLife(Instant now) {
		if (reservedLives < 1) {
			throw new IllegalStateException("No hay vidas en juego para liberar");
		}
		reservedLives--;
		updatedAt = now;
	}

	/** Pierde una vida en juego: bajan las vidas y las reservadas. */
	public int loseReservedLife(Instant now) {
		requireOpen();
		if (reservedLives < 1) {
			throw new IllegalStateException("No hay vidas en juego para perder");
		}
		reservedLives--;
		lives--;
		updatedAt = now;
		return lives;
	}

	public int availableLives() {
		return lives - reservedLives;
	}

	/**
	 * Retiro o archivo. Archivar una cerrada por retiro la cierra para siempre y deja dicho que el alumno
	 * ya estaba retirado ({@link #withdrawnAtArchive()}); lo demás no cambia nada.
	 */
	public boolean close(AccountStatus reason, Instant now) {
		if (reason == AccountStatus.OPEN) {
			throw new IllegalArgumentException("Cerrar es por retiro o por archivo");
		}
		if (status == AccountStatus.ARCHIVED || status == reason) {
			return false;
		}
		if (status == AccountStatus.OPEN) {
			closedAt = now;
		} else {
			withdrawnAtArchive = true;
		}
		status = reason;
		updatedAt = now;
		return true;
	}

	/** Solo una cerrada por retiro se reabre, con lo que tenía. Una archivada no se reabre nunca. */
	public boolean reopen(UUID enrollment, Instant now) {
		if (status != AccountStatus.UNENROLLED) {
			return false;
		}
		status = AccountStatus.OPEN;
		closedAt = null;
		if (enrollment != null) {
			enrollmentId = enrollment;
		}
		updatedAt = now;
		return true;
	}

	public boolean isOpen() {
		return status == AccountStatus.OPEN;
	}

	private void requireOpen() {
		if (!isOpen()) {
			throw new IllegalStateException("La cuenta está cerrada (" + status + ")");
		}
	}

	public UUID id() {
		return id;
	}

	public UUID cohortId() {
		return cohortId;
	}

	public UUID studentId() {
		return studentId;
	}

	public UUID enrollmentId() {
		return enrollmentId;
	}

	public BigDecimal balance() {
		return balance;
	}

	public int lives() {
		return lives;
	}

	public int reservedLives() {
		return reservedLives;
	}

	public AccountStatus status() {
		return status;
	}

	public Instant closedAt() {
		return closedAt;
	}

	/** Si se archivó con el alumno ya retirado. */
	public boolean withdrawnAtArchive() {
		return withdrawnAtArchive;
	}

	public Instant createdAt() {
		return createdAt;
	}
}
