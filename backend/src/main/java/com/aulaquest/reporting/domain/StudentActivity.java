package com.aulaquest.reporting.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.reporting.domain.risk.StudentProgress;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;

/**
 * Lo que hizo un alumno en una cohorte: intentos, desafíos resueltos, vidas agotadas y la última
 * actividad. La última actividad nunca retrocede: un evento que llega tarde no la mueve para atrás. Lo que
 * solo cuenta ({@code count...}) no la mueve: no es algo que el alumno haya hecho en ese momento.
 */
@Entity
@Table(name = "reporting_student_activity")
public class StudentActivity {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(name = "account_id", nullable = false, updatable = false)
	private UUID accountId;

	@Column(nullable = false)
	private int attempts;

	@Column(name = "challenges_passed", nullable = false)
	private int challengesPassed;

	@Column(name = "challenges_failed", nullable = false)
	private int challengesFailed;

	@Column(name = "lives_exhausted", nullable = false)
	private int livesExhausted;

	@Column(name = "last_activity_at", nullable = false)
	private Instant lastActivityAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected StudentActivity() {
	}

	/** Una fila nueva, sin nada contado todavía: la llena la actividad que la crea. */
	public StudentActivity(UUID cohortId, UUID accountId, Instant at, Instant now) {
		this.cohortId = Objects.requireNonNull(cohortId);
		this.accountId = Objects.requireNonNull(accountId);
		this.lastActivityAt = Instants.micros(at);
		this.updatedAt = Instants.micros(now);
	}

	/** Entregó un intento. */
	public void attempted(Instant at, Instant now) {
		attempts = Math.addExact(attempts, 1);
		touched(at, now);
	}

	/** Resolvió un desafío: lo aprobó, o lo falló sin intentos que le queden. */
	public void settled(boolean passed, Instant at, Instant now) {
		if (passed) {
			challengesPassed = Math.addExact(challengesPassed, 1);
		} else {
			challengesFailed = Math.addExact(challengesFailed, 1);
		}
		touched(at, now);
	}

	/**
	 * Los desafíos resueltos, como están ahora: reemplaza en vez de sumar, porque un desaprobado puede pasar a
	 * aprobado con una vida. No mueve la última actividad.
	 */
	public void results(int passed, int failed, Instant now) {
		if (passed < 0 || failed < 0) {
			throw new IllegalArgumentException("Los contadores de actividad no pueden ser negativos");
		}
		challengesPassed = passed;
		challengesFailed = failed;
		updatedAt = Instants.micros(now);
	}

	/** El alumno hizo algo en ese momento. */
	public void active(Instant at, Instant now) {
		touched(at, now);
	}

	/** Los intentos corregidos, como están ahora: reemplaza en vez de sumar. No mueve la última actividad. */
	public void attempts(int total, Instant now) {
		if (total < 0) {
			throw new IllegalArgumentException("Los contadores de actividad no pueden ser negativos");
		}
		attempts = total;
		updatedAt = Instants.micros(now);
	}

	/** Unas vidas agotadas que se suman sin mover la última actividad. */
	public void countLivesExhausted(Instant now) {
		livesExhausted = Math.addExact(livesExhausted, 1);
		updatedAt = Instants.micros(now);
	}

	/** Agotó las vidas. */
	public void livesExhausted(Instant at, Instant now) {
		livesExhausted = Math.addExact(livesExhausted, 1);
		touched(at, now);
	}

	/** Con la fecha de inscripción, lo que necesita la regla de riesgo. */
	public StudentProgress progress(Instant enrolledAt) {
		return new StudentProgress(attempts, challengesPassed, challengesFailed, livesExhausted, lastActivityAt,
				enrolledAt);
	}

	private void touched(Instant at, Instant now) {
		Instant when = Instants.micros(at);
		if (when.isAfter(lastActivityAt)) {
			lastActivityAt = when;
		}
		updatedAt = Instants.micros(now);
	}

	public UUID cohortId() {
		return cohortId;
	}

	public UUID accountId() {
		return accountId;
	}

	public int attempts() {
		return attempts;
	}

	public int challengesPassed() {
		return challengesPassed;
	}

	public int challengesFailed() {
		return challengesFailed;
	}

	public int livesExhausted() {
		return livesExhausted;
	}

	public Instant lastActivityAt() {
		return lastActivityAt;
	}
}
