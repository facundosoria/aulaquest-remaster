package com.aulaquest.reporting.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.reporting.domain.StudentActivity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;

/** La actividad de los alumnos, de la organización del hilo. */
public interface StudentActivities {

	/** Guarda ya, para que dos altas del mismo alumno a la vez choquen acá contra el índice único. */
	StudentActivity saveAndFlush(StudentActivity activity);

	/** La fila bloqueada hasta el final de la transacción: dos eventos del mismo alumno no se pisan. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<StudentActivity> findForUpdateByCohortIdAndAccountId(UUID cohortId, UUID accountId);

	Optional<StudentActivity> findByCohortIdAndAccountId(UUID cohortId, UUID accountId);

	/** Toda la cohorte, también la de alumnos que ya no la cursan: el que lee elige a quién mira. */
	List<StudentActivity> findByCohortId(UUID cohortId);
}
