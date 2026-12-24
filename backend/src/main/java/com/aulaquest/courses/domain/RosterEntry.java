package com.aulaquest.courses.domain;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.courses.domain.rules.EnrollmentRules;
import com.aulaquest.courses.domain.rules.RosterCsv;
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

/** Una persona que se espera en una cohorte. Tiene datos personales: no va al log ni a los errores. */
@Entity
@Table(name = "courses_roster_entry")
public class RosterEntry {

	/** Por cohorte, en cualquier estado. */
	public static final int MAX_PER_COHORT = 350;

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Version
	private Integer version;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(nullable = false, updatable = false)
	private String email;

	@Column(name = "first_names", nullable = false)
	private String firstNames;

	@Column(name = "last_names", nullable = false)
	private String lastNames;

	@Column(name = "student_number")
	private String studentNumber;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private RosterStatus status;

	/** La cuenta que usó la fila para quedar inscripta. */
	@Column(name = "account_id")
	private UUID accountId;

	@Column(name = "queued_at")
	private Instant queuedAt;

	/** Cuándo salió el último correo para esta fila. */
	@Column(name = "invited_at")
	private Instant invitedAt;

	@Column(name = "created_by", nullable = false, updatable = false)
	private UUID createdBy;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected RosterEntry() {
	}

	/** @param row ya normalizada y comprobada */
	public RosterEntry(UUID cohortId, RosterCsv.Row row, UUID by, Instant now) {
		this.cohortId = cohortId;
		this.email = row.email();
		this.firstNames = row.firstNames();
		this.lastNames = row.lastNames();
		this.studentNumber = row.studentNumber();
		this.status = RosterStatus.NOT_INVITED;
		this.createdBy = by;
		this.createdAt = now;
	}

	@Enumerated(EnumType.STRING)
	@Column(name = "not_sent_reason")
	private EnrollmentRules.Closed notSentReason;

	@Column(name = "self_requested")
	private boolean selfRequested;

	/** Esa cuenta quedó inscripta por esta fila. */
	public void use(UUID accountId) {
		if (isUsed()) {
			throw new IllegalStateException("La fila de la lista ya se usó.");
		}
		this.accountId = accountId;
		this.status = RosterStatus.ENROLLED;
	}

	/** Queda esperando su invitación; una usada o ya encolada no cambia. */
	public boolean queue(Instant now) {
		if (isUsed()) {
			return false;
		}
		// Si el personal la pide, vale su cupo de reenvío aunque ya la hubiera pedido la persona.
		this.selfRequested = false;
		if (status == RosterStatus.QUEUED) {
			return false;
		}
		this.status = RosterStatus.QUEUED;
		this.queuedAt = now;
		this.notSentReason = null;
		return true;
	}

	/** La pide la propia persona con el código. La que ya está en cola no cambia. */
	public void queueByRequest(Instant now) {
		if (status != RosterStatus.QUEUED && queue(now)) {
			this.selfRequested = true;
		}
	}

	public boolean selfRequested() {
		return selfRequested;
	}

	/** Sale de la cola sin que se le mande nada: queda como estaba. */
	public void unqueue() {
		this.status = invitedAt == null ? RosterStatus.NOT_INVITED : RosterStatus.INVITED;
		this.queuedAt = null;
	}

	/** No se la invita porque no se podría inscribir: el docente ve el motivo y decide cuándo volver a pedirlo. */
	public void holdBack(EnrollmentRules.Closed reason) {
		this.status = RosterStatus.NOT_INVITED;
		this.queuedAt = null;
		this.notSentReason = reason;
	}

	/** Al final de la cola: lo que falló por un rato no frena a las de atrás. */
	public void defer(Instant now) {
		this.queuedAt = now;
	}

	public EnrollmentRules.Closed notSentReason() {
		return notSentReason;
	}

	public void invited(Instant when) {
		this.status = RosterStatus.INVITED;
		this.queuedAt = null;
		this.invitedAt = when;
		this.notSentReason = null;
	}

	public void cannotInvite() {
		this.status = RosterStatus.CANNOT_INVITE;
		this.queuedAt = null;
	}

	public Instant queuedAt() {
		return queuedAt;
	}

	public Instant invitedAt() {
		return invitedAt;
	}

	/** Si ya sirvió para inscribir a alguien: esa no se borra. */
	public boolean isUsed() {
		return status == RosterStatus.ENROLLED || accountId != null;
	}

	public UUID cohortId() {
		return cohortId;
	}

	public UUID id() {
		return id;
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

	/** {@code null} si no vino en la lista. */
	public String studentNumber() {
		return studentNumber;
	}

	public RosterStatus status() {
		return status;
	}
}
