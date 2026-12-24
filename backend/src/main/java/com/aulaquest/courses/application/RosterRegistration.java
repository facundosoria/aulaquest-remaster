package com.aulaquest.courses.application;

import com.aulaquest.courses.domain.Cohort;
import com.aulaquest.courses.domain.port.Cohorts;
import com.aulaquest.courses.domain.port.RosterEntries;
import com.aulaquest.courses.domain.rules.InvitationCodes;
import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.identity.spi.StudentRegistrationSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * El registro con código, del lado de la lista: deja la fila en cola, y {@link RosterSender} la manda con el mismo
 * tope y las mismas reglas que las del botón del docente.
 */
@Service
class RosterRegistration implements StudentRegistrationSource {

	private final Cohorts cohorts;
	private final RosterEntries entries;
	private final RosterEnrollments enrollments;
	private final CoursesTime time;

	RosterRegistration(Cohorts cohorts, RosterEntries entries, RosterEnrollments enrollments, CoursesTime time) {
		this.cohorts = cohorts;
		this.entries = entries;
		this.enrollments = enrollments;
		this.time = time;
	}

	@Override
	@Transactional
	public void request(String invitationCode, String email) {
		InvitationCodes.normalize(invitationCode)
				.flatMap(code -> cohorts.findFirstByInvitationCodeAndActiveTrueAndStatusOrderByUpdatedAtDesc(code,
						CohortStatus.ACTIVE))
				.map(Cohort::id)
				.filter(cohortId -> !enrollments.emails(cohortId).contains(email))
				.flatMap(cohortId -> entries.findForUpdateByCohortIdAndEmail(cohortId, email))
				.ifPresent(entry -> entry.queueByRequest(time.now()));
	}
}
