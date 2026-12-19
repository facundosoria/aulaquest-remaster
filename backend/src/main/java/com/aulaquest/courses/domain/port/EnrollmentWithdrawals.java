package com.aulaquest.courses.domain.port;

import java.util.List;
import java.util.UUID;

import com.aulaquest.courses.domain.EnrollmentWithdrawal;

/** Los retiros de inscripciones de la organización del hilo. */
public interface EnrollmentWithdrawals {

	EnrollmentWithdrawal save(EnrollmentWithdrawal withdrawal);

	List<EnrollmentWithdrawal> findByEnrollmentId(UUID enrollmentId);
}
