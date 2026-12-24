package com.aulaquest.courses.domain;

import java.time.Instant;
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

/**
 * El pedido de un alumno para cursar una cohorte. Nace pendiente; un docente la aprueba o la
 * rechaza, siempre con un motivo. Retirarla la deja inactiva (deja de contar) y queda registrado en
 * {@link EnrollmentWithdrawal}; el retiro se puede deshacer.
 *
 * <p>Que la cohorte esté activa, que haya lugar o que el legajo no lo use otro lo revisa quien guarda.
 */
@Entity
@Table(name = "courses_enrollment")
public class Enrollment {

	public static final int MAX_STUDENT_NUMBER = 30;
	public static final int MAX_REASON = 500;

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	/** Dos docentes que resuelven la misma a la vez: uno recibe 409 en vez de pisar al otro. */
	@Version
	private Integer version;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(name = "account_id", nullable = false, updatable = false)
	private UUID accountId;

	@Column(name = "student_number", nullable = false, updatable = false)
	private String studentNumber;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private EnrollmentType type;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private EnrollmentStatus status;

	@Column(name = "decision_reason")
	private String decisionReason;

	@Enumerated(EnumType.STRING)
	@Column(name = "final_status")
	private FinalStatus finalStatus;

	@Column(name = "enrolled_at", nullable = false, updatable = false)
	private Instant enrolledAt;

	/** {@code false}: retirada. */
	@Column(nullable = false)
	private boolean active;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Column(name = "updated_by", nullable = false)
	private UUID updatedBy;

	protected Enrollment() {
	}

	/** El alumno se inscribió con el código: queda pendiente. */
	public static Enrollment pending(UUID cohortId, UUID accountId, String studentNumber, Instant now) {
		Enrollment enrollment = new Enrollment();
		enrollment.cohortId = cohortId;
		enrollment.accountId = accountId;
		enrollment.studentNumber = studentNumber(studentNumber);
		enrollment.type = EnrollmentType.INVITATION_CODE;
		enrollment.status = EnrollmentStatus.PENDING;
		enrollment.active = true;
		enrollment.enrolledAt = now;
		enrollment.updatedAt = now;
		enrollment.updatedBy = accountId;
		return enrollment;
	}

	/**
	 * El alumno figuraba en la lista de la cohorte con el correo de su cuenta: nace validada, sin que nadie apruebe y
	 * sin motivo.
	 */
	public static Enrollment fromRoster(UUID cohortId, UUID accountId, String studentNumber, Instant now) {
		Enrollment enrollment = pending(cohortId, accountId, studentNumber, now);
		enrollment.type = EnrollmentType.ROSTER;
		enrollment.status = EnrollmentStatus.VALIDATED;
		return enrollment;
	}

	/** El legajo como se guarda y se compara: sin espacios alrededor, de 1 a 30 caracteres. */
	public static String studentNumber(String raw) {
		return Texts.required(raw, MAX_STUDENT_NUMBER, "El número de legajo");
	}

	/** El motivo de aprobar, rechazar o retirar: obligatorio, hasta 500 caracteres. */
	public static String reason(String raw) {
		return Texts.required(raw, MAX_REASON, "El motivo");
	}

	public void approve(String reason, UUID by, Instant now) {
		resolve(EnrollmentStatus.VALIDATED, reason, by, now);
		this.type = EnrollmentType.MANUAL_TEACHER;
	}

	public void reject(String reason, UUID by, Instant now) {
		resolve(EnrollmentStatus.REJECTED, reason, by, now);
	}

	/**
	 * Se retira una pendiente o una validada. El registro de quién y por qué se devuelve para guardarlo.
	 */
	public EnrollmentWithdrawal withdraw(String reason, UUID by, Instant now) {
		String why = reason(reason);
		if (!holdsPlace()) {
			throw new ProblemException(ProblemType.CONFLICT,
					active ? "Solo se retira una inscripción pendiente o validada." : "La inscripción ya está retirada.");
		}
		this.active = false;
		touch(by, now);
		return new EnrollmentWithdrawal(id, why, by, now);
	}

	/** Deshace el retiro: conserva estado, legajo y condición final. El registro del retiro queda. */
	public void reactivate(UUID by, Instant now) {
		if (active) {
			throw new ProblemException(ProblemType.CONFLICT, "La inscripción ya está activa.");
		}
		this.active = true;
		touch(by, now);
	}

	/** Solo de un alumno que cursa: validada y sin retirar. Cargarla de nuevo la reemplaza. */
	public void recordFinalStatus(FinalStatus finalStatus, UUID by, Instant now) {
		if (finalStatus == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Falta la condición final.");
		}
		if (!isValidatedAndActive()) {
			throw new ProblemException(ProblemType.CONFLICT,
					"La condición final es solo de inscripciones validadas y sin retirar.");
		}
		this.finalStatus = finalStatus;
		touch(by, now);
	}

	/** Ocupa un lugar en la cohorte: sin retirar, y pendiente o validada. */
	public boolean holdsPlace() {
		return active && (status == EnrollmentStatus.PENDING || status == EnrollmentStatus.VALIDATED);
	}

	public boolean isValidatedAndActive() {
		return active && status == EnrollmentStatus.VALIDATED;
	}

	private void resolve(EnrollmentStatus next, String reason, UUID by, Instant now) {
		String why = reason(reason);
		if (!active || status != EnrollmentStatus.PENDING) {
			throw new ProblemException(ProblemType.CONFLICT, "Solo se resuelve una inscripción pendiente.");
		}
		this.status = next;
		this.decisionReason = why;
		touch(by, now);
	}

	private void touch(UUID by, Instant now) {
		this.updatedAt = now;
		this.updatedBy = by;
	}

	public UUID id() {
		return id;
	}

	public UUID cohortId() {
		return cohortId;
	}

	public UUID accountId() {
		return accountId;
	}

	public String studentNumber() {
		return studentNumber;
	}

	public EnrollmentType type() {
		return type;
	}

	public EnrollmentStatus status() {
		return status;
	}

	public String decisionReason() {
		return decisionReason;
	}

	public FinalStatus finalStatus() {
		return finalStatus;
	}

	public Instant enrolledAt() {
		return enrolledAt;
	}

	public boolean isActive() {
		return active;
	}
}
