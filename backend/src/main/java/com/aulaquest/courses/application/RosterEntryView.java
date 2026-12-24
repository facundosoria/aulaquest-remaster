package com.aulaquest.courses.application;

import java.util.UUID;

import com.aulaquest.courses.domain.RosterEntry;
import com.aulaquest.courses.domain.RosterStatus;
import com.aulaquest.courses.domain.rules.EnrollmentRules;

public record RosterEntryView(UUID id, String email, String firstNames, String lastNames, String studentNumber,
		RosterStatus status, EnrollmentRules.Closed notSentReason) {

	static RosterEntryView of(RosterEntry entry) {
		return of(entry, entry.status());
	}

	static RosterEntryView of(RosterEntry entry, RosterStatus shown) {
		return new RosterEntryView(entry.id(), entry.email(), entry.firstNames(), entry.lastNames(),
				entry.studentNumber(), shown, entry.notSentReason());
	}

	/** Sin los datos de la persona: registrar este record no tiene que escribirlos. */
	@Override
	public String toString() {
		return "RosterEntryView[" + id + "]";
	}
}
