package com.aulaquest.courses.domain.port;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.aulaquest.courses.domain.Cohort;
import com.aulaquest.courses.domain.CohortProfessor;
import com.aulaquest.courses.domain.EnrollmentStatus;
import com.aulaquest.courses.domain.StaffAssignment;
import com.aulaquest.courses.spi.CohortStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

/** Las cohortes de la organización del hilo. Una dada de baja ({@code active = false}) no aparece. */
public interface Cohorts {

	Cohort save(Cohort cohort);

	/** Guarda ya, para que un nombre o un código tomado a la vez choque acá contra el índice único. */
	Cohort saveAndFlush(Cohort cohort);

	Optional<Cohort> findByIdAndActiveTrue(UUID id);

	List<Cohort> findByIdInAndActiveTrue(Collection<UUID> ids);

	/**
	 * La fila bloqueada hasta el final de la transacción. Inscribirse, cargar condiciones finales y
	 * archivar pasan por acá: uno espera al otro, y el archivo nunca ve un lote a medias ni una
	 * inscripción que entró mientras contaba.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Cohort> findForUpdateByIdAndActiveTrue(UUID id);

	/**
	 * La fila bloqueada para compartir: espera a quien la tenga para escribir (retirar, archivar) y le
	 * hace esperar. No relee una cohorte ya cargada en la transacción: el estado se pregunta aparte.
	 */
	@Lock(LockModeType.PESSIMISTIC_READ)
	Optional<Cohort> findForShareByIdAndActiveTrue(UUID id);

	/** El estado, leído de la base sin cargar la cohorte. */
	@Query("select c.status from Cohort c where c.id = :id and c.active = true")
	Optional<CohortStatus> findStatusById(UUID id);

	/** La cohorte viva (borrador o activa) que tiene ese código, bloqueada como la anterior. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Cohort> findForUpdateByInvitationCodeAndActiveTrueAndStatusIn(String code,
			Collection<CohortStatus> statuses);

	/** La última archivada que tuvo ese código: para decirle al alumno que ya cerró, y no que no existe. */
	Optional<Cohort> findFirstByInvitationCodeAndActiveTrueAndStatusOrderByUpdatedAtDesc(String code,
			CohortStatus status);

	boolean existsByInvitationCodeAndActiveTrueAndStatusInAndIdNot(String code, Collection<CohortStatus> statuses,
			UUID exceptId);

	boolean existsByDisplayNameKeyAndActiveTrueAndIdNot(String displayNameKey, UUID exceptId);

	/** Si la materia tiene alguna cohorte sin dar de baja, en cualquier estado. */
	boolean existsByCourseBase_IdAndActiveTrue(UUID courseBaseId);

	List<Cohort> findByStatusAndActiveTrue(CohortStatus status);

	/** Todas, con los filtros que vengan ({@code null} es sin filtro). */
	@Query("""
			select c from Cohort c
			where c.active = true
			  and (:status is null or c.status = :status)
			  and (:courseBaseId is null or c.courseBase.id = :courseBaseId)
			""")
	Page<Cohort> findAllFiltered(CohortStatus status, UUID courseBaseId, Pageable pageable);

	/**
	 * Las que da la cuenta (solo si {@code teaching}: hoy su rol le deja darlas) o en las que cursa ({@code validated}),
	 * con los mismos filtros.
	 */
	@Query("""
			select c from Cohort c
			where c.active = true
			  and (:status is null or c.status = :status)
			  and (:courseBaseId is null or c.courseBase.id = :courseBaseId)
			  and ((:teaching = true
			        and exists (select 1 from CohortProfessor p where p.cohort = c and p.accountId = :accountId))
			       or exists (select 1 from Enrollment e where e.cohortId = c.id and e.accountId = :accountId
			                  and e.active = true and e.status = :validated))
			""")
	Page<Cohort> findVisibleTo(UUID accountId, boolean teaching, EnrollmentStatus validated, CohortStatus status, UUID courseBaseId,
			Pageable pageable);

	/** Los papeles de la cuenta en esas cohortes, de una vez. */
	@Query("select p from CohortProfessor p where p.accountId = :accountId and p.cohort.id in :cohortIds")
	List<CohortProfessor> findProfessorships(UUID accountId, Collection<UUID> cohortIds);

	/** Si la cuenta da alguna cohorte sin dar de baja y sin ese estado. */
	@Query("""
			select count(p) > 0 from CohortProfessor p
			where p.accountId = :accountId and p.cohort.active = true and p.cohort.status <> :archived
			""")
	boolean teachesUnarchived(UUID accountId, CohortStatus archived);

	@Query("select p.cohort.id from CohortProfessor p where p.accountId = :accountId and p.cohort.active = true")
	Set<UUID> findIdsWhereStaff(UUID accountId);

	/** Quién da la cohorte, con su papel y en el orden en que se asignó. Vacío si la cohorte se dio de baja. */
	@Query("""
			select new com.aulaquest.courses.domain.StaffAssignment(p.accountId, p.role, p.cohort.status)
			from CohortProfessor p
			where p.cohort.id = :cohortId and p.cohort.active = true
			order by p.createdAt, p.id
			""")
	List<StaffAssignment> findStaff(UUID cohortId);
}
