package com.aulaquest.courses.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.aulaquest.courses.domain.rules.EnrollmentRules;
import com.aulaquest.courses.domain.rules.NameKeys;
import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.courses.spi.StaffRole;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.TenantId;

/**
 * Una materia dictada en un período, con sus docentes. Nace en borrador, se activa (y recibe su
 * código de inscripción) y se archiva; solo se avanza. Se puede dar de baja en cualquier estado:
 * deja de verse.
 *
 * <p>Lo que la cohorte sabe sola lo revisa acá: fechas, transiciones, docentes sin repetir y al menos
 * uno. Lo que depende de otras filas (que el nombre o el código no estén tomados, que no queden
 * inscripciones pendientes) lo revisa quien la guarda.
 */
@Entity
@Table(name = "courses_cohort")
public class Cohort {

	public static final int MAX_DISPLAY_NAME = 200;
	/** Tope de docentes por cohorte, para que un pedido no traiga una lista sin fin. */
	public static final int MAX_PROFESSORS = 50;

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Version
	private Integer version;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "course_base_id", nullable = false, updatable = false)
	private CourseBase courseBase;

	@Column(name = "display_name")
	private String displayName;

	@Column(name = "display_name_key")
	private String displayNameKey;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private CohortStatus status;

	@Column(name = "start_date", nullable = false)
	private LocalDate startDate;

	@Column(name = "end_date", nullable = false)
	private LocalDate endDate;

	@Column(name = "enrollment_start_date")
	private LocalDate enrollmentStartDate;

	@Column(name = "enrollment_deadline")
	private LocalDate enrollmentDeadline;

	@Column(name = "max_students")
	private Integer maxStudents;

	/** Guardado en mayúsculas. Queda escrito al archivar, pero ya no es de la cohorte: otra lo puede tomar. */
	@Column(name = "invitation_code")
	private String invitationCode;

	/** {@code false}: dada de baja. */
	@Column(nullable = false)
	private boolean active;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "created_by", nullable = false, updatable = false)
	private UUID createdBy;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Column(name = "updated_by", nullable = false)
	private UUID updatedBy;

	@OneToMany(mappedBy = "cohort", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("createdAt, id")
	private List<CohortProfessor> professors = new ArrayList<>();

	protected Cohort() {
	}

	/**
	 * Una cohorte en borrador, sin código.
	 *
	 * @param courseBase una materia activa: que lo sea lo revisa quien crea
	 * @param today el día de hoy en la organización: el inicio no puede ser anterior
	 * @param professors al menos uno, sin repetir; que sean cuentas válidas lo revisa quien crea
	 */
	public Cohort(CourseBase courseBase, LocalDate startDate, LocalDate endDate, String displayName,
			EnrollmentRules enrollmentRules, List<ProfessorAssignment> professors, LocalDate today, UUID by,
			Instant now) {
		if (startDate != null && today != null && startDate.isBefore(today)) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El inicio de la cohorte no puede estar en el pasado.");
		}
		this.courseBase = courseBase;
		this.status = CohortStatus.DRAFT;
		this.active = true;
		this.createdAt = now;
		this.createdBy = by;
		schedule(startDate, endDate, displayName, enrollmentRules);
		requireProfessors(professors);
		professors.forEach(professor -> this.professors.add(
				new CohortProfessor(this, professor.accountId(), professor.role(), now)));
		touch(by, now);
	}

	/** Cambia fechas, nombre y reglas de inscripción. Una archivada no se edita. */
	public void edit(LocalDate startDate, LocalDate endDate, String displayName, EnrollmentRules enrollmentRules,
			UUID by, Instant now) {
		requireNotArchived();
		schedule(startDate, endDate, displayName, enrollmentRules);
		touch(by, now);
	}

	/**
	 * Borrador a activa, si su materia está activa. Si ya tenía un código propio lo conserva; si no,
	 * toma el que se le pasa.
	 *
	 * @param generatedCode un código libre, ya normalizado
	 */
	public void activate(String generatedCode, UUID by, Instant now) {
		if (status != CohortStatus.DRAFT) {
			throw new ProblemException(ProblemType.CONFLICT, "Solo se activa una cohorte en borrador; esta está " + status + ".");
		}
		if (!courseBase.isActive()) {
			throw new ProblemException(ProblemType.CONFLICT, "La materia de la cohorte está desactivada: no se activa.");
		}
		this.status = CohortStatus.ACTIVE;
		if (invitationCode == null) {
			this.invitationCode = generatedCode;
		}
		touch(by, now);
	}

	/** Activa a archivada. Que no quede nada pendiente lo revisa quien archiva. El código queda libre. */
	public void archive(UUID by, Instant now) {
		if (status != CohortStatus.ACTIVE) {
			throw new ProblemException(ProblemType.CONFLICT, "Solo se archiva una cohorte activa; esta está " + status + ".");
		}
		this.status = CohortStatus.ARCHIVED;
		touch(by, now);
	}

	/** Baja lógica: en cualquier estado. Su código y su nombre quedan libres. */
	public void delete(UUID by, Instant now) {
		this.active = false;
		touch(by, now);
	}

	/** @param code ya normalizado ({@code InvitationCodes.normalize}); que no lo tenga otra lo revisa quien guarda */
	public void changeInvitationCode(String code, UUID by, Instant now) {
		requireNotArchived();
		this.invitationCode = code;
		touch(by, now);
	}

	public void assign(ProfessorAssignment professor, UUID by, Instant now) {
		requireNotArchived();
		if (roleOf(professor.accountId()).isPresent()) {
			throw new ProblemException(ProblemType.CONFLICT, "Esa cuenta ya da esta cohorte.");
		}
		if (professors.size() >= MAX_PROFESSORS) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"Una cohorte tiene hasta " + MAX_PROFESSORS + " docentes.");
		}
		professors.add(new CohortProfessor(this, professor.accountId(), professor.role(), now));
		touch(by, now);
	}

	/** Pasar a solo lectura al último gestor o docente es 409, como en el sistema viejo. */
	public void changeRole(UUID accountId, StaffRole role, UUID by, Instant now) {
		requireNotArchived();
		if (role == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Falta el papel en la cohorte.");
		}
		CohortProfessor professor = professor(accountId);
		if (!role.canWrite()) {
			requireAnotherWriter(professor);
		}
		professor.changeRole(role);
		touch(by, now);
	}

	/**
	 * Una cohorte nunca queda sin docentes ni sin un gestor o docente que la maneje: quitar al último
	 * es 409, como en el sistema viejo.
	 */
	public void unassign(UUID accountId, UUID by, Instant now) {
		requireNotArchived();
		CohortProfessor professor = professor(accountId);
		if (professors.size() == 1) {
			throw new ProblemException(ProblemType.CONFLICT, "Es el único docente: la cohorte no puede quedar sin docentes.");
		}
		requireAnotherWriter(professor);
		professors.remove(professor);
		touch(by, now);
	}

	public Optional<StaffRole> roleOf(UUID accountId) {
		return professors.stream().filter(professor -> professor.accountId().equals(accountId))
				.map(CohortProfessor::role).findFirst();
	}

	/** Si su código sirve para inscribirse o para que otra no lo tome: la cohorte está viva y sin archivar. */
	public boolean holdsInvitationCode() {
		return active && status != CohortStatus.ARCHIVED && invitationCode != null;
	}

	public EnrollmentRules enrollmentRules() {
		return new EnrollmentRules(enrollmentStartDate, enrollmentDeadline, maxStudents);
	}

	/** El nombre visible o, si no tiene, el de la materia. */
	public String name() {
		return displayName != null ? displayName : courseBase.name();
	}

	private void schedule(LocalDate startDate, LocalDate endDate, String displayName, EnrollmentRules rules) {
		if (startDate == null || endDate == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "La cohorte lleva fecha de inicio y de fin.");
		}
		if (!startDate.isBefore(endDate)) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El inicio de la cohorte tiene que ser anterior al fin.");
		}
		EnrollmentRules enrollment = rules == null ? EnrollmentRules.NONE : rules;
		if (enrollment.closesOn() != null && enrollment.closesOn().isAfter(endDate)) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"El cierre de la inscripción no puede ser posterior al fin de la cohorte.");
		}
		String name = Texts.optional(displayName, MAX_DISPLAY_NAME, "El nombre de la cohorte");
		String key = NameKeys.of(name);
		if (name != null && key == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El nombre de la cohorte tiene que tener letras o números.");
		}
		this.startDate = startDate;
		this.endDate = endDate;
		this.displayName = name;
		this.displayNameKey = key;
		this.enrollmentStartDate = enrollment.opensOn();
		this.enrollmentDeadline = enrollment.closesOn();
		this.maxStudents = enrollment.maxStudents();
	}

	private static void requireProfessors(List<ProfessorAssignment> professors) {
		if (professors == null || professors.isEmpty()) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "La cohorte lleva al menos un docente.");
		}
		if (professors.size() > MAX_PROFESSORS) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Una cohorte tiene hasta " + MAX_PROFESSORS + " docentes.");
		}
		Set<UUID> seen = new HashSet<>();
		for (ProfessorAssignment professor : professors) {
			if (professor == null) {
				throw new ProblemException(ProblemType.VALIDATION_ERROR, "Un docente de la lista viene vacío.");
			}
			if (!seen.add(professor.accountId())) {
				throw new ProblemException(ProblemType.VALIDATION_ERROR, "Un docente está repetido en la lista.");
			}
		}
	}

	/** Si {@code leaving} escribe, que quede otro que escriba (sistema viejo: {@code ensureAnotherResponsible}). */
	private void requireAnotherWriter(CohortProfessor leaving) {
		boolean anotherWrites = professors.stream()
				.anyMatch(other -> other != leaving && other.role().canWrite());
		if (leaving.role().canWrite() && !anotherWrites) {
			throw new ProblemException(ProblemType.CONFLICT,
					"Es el único gestor o docente con escritura: la cohorte no puede quedar sin quien la maneje.");
		}
	}

	private CohortProfessor professor(UUID accountId) {
		return professors.stream().filter(professor -> professor.accountId().equals(accountId)).findFirst()
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "Esa cuenta no da esta cohorte."));
	}

	private void requireNotArchived() {
		if (status == CohortStatus.ARCHIVED) {
			throw new ProblemException(ProblemType.CONFLICT, "La cohorte está archivada: no se cambia.");
		}
	}

	private void touch(UUID by, Instant now) {
		this.updatedAt = now;
		this.updatedBy = by;
	}

	public UUID id() {
		return id;
	}

	public CourseBase courseBase() {
		return courseBase;
	}

	public String displayName() {
		return displayName;
	}

	/** {@code null} si no tiene nombre visible. */
	public String displayNameKey() {
		return displayNameKey;
	}

	public CohortStatus status() {
		return status;
	}

	public LocalDate startDate() {
		return startDate;
	}

	public LocalDate endDate() {
		return endDate;
	}

	public String invitationCode() {
		return invitationCode;
	}

	public boolean isActive() {
		return active;
	}

	public List<CohortProfessor> professors() {
		return List.copyOf(professors);
	}

	public Instant createdAt() {
		return createdAt;
	}
}
