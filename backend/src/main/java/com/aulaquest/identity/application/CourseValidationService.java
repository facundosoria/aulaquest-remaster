package com.aulaquest.identity.application;

import java.util.UUID;

import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.port.RowLocks;
import com.aulaquest.identity.spi.CourseValidations;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** La cuenta del alumno que ya está en un curso deja de estar pendiente ({@link CourseValidations}). */
@Service
public class CourseValidationService implements CourseValidations {

	private final RowLocks locks;

	public CourseValidationService(RowLocks locks) {
		this.locks = locks;
	}

	/** Con la fila bloqueada: dos validaciones a la vez hacen un solo cambio y ninguna falla. */
	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void studentValidated(UUID accountId) {
		locks.lockAccount(accountId).ifPresent(Account::completeCourseValidation);
	}
}
