package com.aulaquest.community.application;

import java.util.UUID;

import com.aulaquest.community.domain.CommunityRole;
import com.aulaquest.community.domain.CommunityStanding;
import com.aulaquest.courses.spi.CohortSummary;

/**
 * La comunidad de una cohorte para quien la pide: su nombre, su papel y lo que puede hacer. Lo que dice
 * {@code can} ya descuenta la cohorte archivada: en una de solo lectura nadie escribe, así que publicar, moderar y
 * armar foros dan {@code false}.
 */
public record CommunityDetails(UUID cohortId, String name, boolean readOnly, CommunityRole role, boolean canPost,
		boolean canModerate, boolean canManageForums, boolean canViewModeration) {

	static CommunityDetails of(CohortSummary cohort, CommunityStanding standing) {
		boolean writable = !standing.readOnly();
		return new CommunityDetails(cohort.id(), cohort.name(), standing.readOnly(), standing.role(),
				writable && standing.canPost(), writable && standing.canModerate(),
				writable && standing.canManageForums(), standing.canViewModeration());
	}
}
