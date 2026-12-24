package com.aulaquest.courses.application;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.aulaquest.courses.domain.port.Enrollments;
import com.aulaquest.identity.spi.AccountDirectory;
import com.aulaquest.identity.spi.AccountSummary;
import org.springframework.stereotype.Component;

/**
 * Los correos de quienes ya tienen una inscripción en la cohorte, en cualquier estado y también retirada: a esos no se
 * los invita. Se llega desde las inscripciones porque aprobar a mano no marca la fila de la lista.
 */
@Component
class RosterEnrollments {

	private final Enrollments enrollments;
	private final AccountDirectory accounts;

	RosterEnrollments(Enrollments enrollments, AccountDirectory accounts) {
		this.enrollments = enrollments;
		this.accounts = accounts;
	}

	/** Las que ocupan lugar en la cohorte. */
	long occupied(UUID cohortId) {
		return enrollments.countByCohortIdAndActiveTrueAndStatusIn(cohortId, EnrollmentService.PLACE_HOLDING);
	}

	/** Como se guardan en la lista: en minúsculas. */
	Set<String> emails(UUID cohortId) {
		Set<UUID> enrolled = enrollments.findAccountIdsByCohortId(cohortId);
		return enrolled.isEmpty() ? Set.of() : accounts.findAll(enrolled).stream().map(AccountSummary::email)
				.map(email -> email.toLowerCase(java.util.Locale.ROOT)).collect(Collectors.toSet());
	}
}
