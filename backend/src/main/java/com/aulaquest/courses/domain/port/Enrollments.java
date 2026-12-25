package com.aulaquest.courses.domain.port;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.aulaquest.courses.domain.Enrollment;
import com.aulaquest.courses.domain.EnrollmentStatus;
import com.aulaquest.courses.spi.CohortStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.Query;

/** Las inscripciones de la organización del hilo. "Activa" es sin retirar. */
public interface Enrollments {

	Enrollment save(Enrollment enrollment);

	/** Guarda ya, para que dos inscripciones iguales a la vez choquen acá contra el índice único. */
	Enrollment saveAndFlush(Enrollment enrollment);

	Optional<Enrollment> findById(UUID id);

	/** Solo la cohorte, sin cargar la inscripción: para bloquear la cohorte antes de leerla. */
	@Query("select e.cohortId from Enrollment e where e.id = :id")
	Optional<UUID> findCohortIdOf(UUID id);

	List<Enrollment> findByIdIn(Collection<UUID> ids);

	/** Cualquier inscripción sin retirar de la cuenta en la cohorte, también una rechazada. */
	boolean existsByCohortIdAndAccountIdAndActiveTrue(UUID cohortId, UUID accountId);

	/** Si alguna vez lo retiraron de la cohorte y esa inscripción sigue retirada. */
	boolean existsByCohortIdAndAccountIdAndActiveFalse(UUID cohortId, UUID accountId);

	boolean existsByCohortIdAndAccountIdAndActiveTrueAndStatus(UUID cohortId, UUID accountId, EnrollmentStatus status);

	boolean existsByCohortIdAndStudentNumberAndActiveTrueAndStatusIn(UUID cohortId, String studentNumber,
			Collection<EnrollmentStatus> statuses);

	long countByCohortIdAndActiveTrueAndStatusIn(UUID cohortId, Collection<EnrollmentStatus> statuses);

	long countByCohortIdAndActiveTrueAndStatus(UUID cohortId, EnrollmentStatus status);

	long countByCohortIdAndActiveTrueAndStatusAndFinalStatusIsNull(UUID cohortId, EnrollmentStatus status);

	/** Las cuentas que tienen alguna inscripción en la cohorte, en cualquier estado y también retirada. */
	@Query("select e.accountId from Enrollment e where e.cohortId = :cohortId")
	Set<UUID> findAccountIdsByCohortId(UUID cohortId);

	/** Las de la cuenta con esos estados, sin retirar y de cohortes que no se dieron de baja. */
	@Query("""
			select e from Enrollment e
			where e.accountId = :accountId and e.active = true and e.status in :statuses
			  and exists (select 1 from Cohort c where c.id = e.cohortId and c.active = true)
			""")
	List<Enrollment> findMine(UUID accountId, Collection<EnrollmentStatus> statuses, Sort sort);

	Page<Enrollment> findByCohortIdAndActive(UUID cohortId, boolean active, Pageable pageable);

	Page<Enrollment> findByCohortIdAndActiveAndStatus(UUID cohortId, boolean active, EnrollmentStatus status,
			Pageable pageable);

	List<Enrollment> findByCohortIdAndActiveTrueAndStatus(UUID cohortId, EnrollmentStatus status);

	/** De esas cuentas, las inscripciones sin retirar con ese estado en la cohorte. Para {@code FinalStatuses}. */
	List<Enrollment> findByCohortIdAndAccountIdInAndActiveTrueAndStatus(UUID cohortId, Collection<UUID> accountIds,
			EnrollmentStatus status);

	/** La de una cuenta. Para {@code CohortRoster.validatedStudent}. */
	Optional<Enrollment> findByCohortIdAndAccountIdAndActiveTrueAndStatus(UUID cohortId, UUID accountId,
			EnrollmentStatus status);

	/** De esas cohortes, en cuáles la cuenta tiene una inscripción sin retirar con ese estado. */
	@Query("""
			select e.cohortId from Enrollment e
			where e.accountId = :accountId and e.active = true and e.status = :status and e.cohortId in :cohortIds
			""")
	Set<UUID> findCohortIdsWith(UUID accountId, EnrollmentStatus status, Collection<UUID> cohortIds);

	/** Si la cuenta tiene una inscripción sin retirar, con alguno de esos estados, en una cohorte sin archivar. */
	@Query("""
			select count(e) > 0 from Enrollment e
			where e.accountId = :accountId and e.active = true and e.status in :statuses
			  and exists (select 1 from Cohort c where c.id = e.cohortId and c.active = true and c.status <> :archived)
			""")
	boolean studiesUnarchived(UUID accountId, Collection<EnrollmentStatus> statuses, CohortStatus archived);

	/** Las cohortes vivas (de cualquier estado) en que la cuenta tiene una inscripción sin retirar con ese estado. */
	@Query("""
			select e.cohortId from Enrollment e
			where e.accountId = :accountId and e.active = true and e.status = :status
			  and exists (select 1 from Cohort c where c.id = e.cohortId and c.active = true)
			""")
	Set<UUID> findLiveCohortIdsWith(UUID accountId, EnrollmentStatus status);
}
