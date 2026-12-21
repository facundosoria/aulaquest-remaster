package com.aulaquest.community.api.dto;

import java.util.UUID;

import com.aulaquest.community.application.CommunityDetails;
import com.aulaquest.community.domain.CommunityRole;

/** La comunidad de una cohorte: quién es quien pide y qué puede hacer. En una cohorte archivada nadie escribe. */
public record CommunityResponse(UUID cohortId, String name, boolean readOnly, CommunityRole myRole, Can can) {

	/** {@code post}: publicar, responder, comentar, votar y reportar; {@code moderate}: moderar; {@code manageForums}; {@code viewModeration}: el registro. */
	public record Can(boolean post, boolean moderate, boolean manageForums, boolean viewModeration) {
	}

	public static CommunityResponse of(CommunityDetails community) {
		return new CommunityResponse(community.cohortId(), community.name(), community.readOnly(), community.role(),
				new Can(community.canPost(), community.canModerate(), community.canManageForums(),
						community.canViewModeration()));
	}
}
