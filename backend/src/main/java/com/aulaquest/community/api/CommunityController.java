package com.aulaquest.community.api;

import java.util.UUID;

import com.aulaquest.community.api.dto.CommunityResponse;
import com.aulaquest.community.application.CommunityService;
import com.aulaquest.community.domain.CommunityPermissions;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** La comunidad de una cohorte. */
@RestController
@RequestMapping("/api/v1/community")
public class CommunityController {

	private final CommunityService community;

	public CommunityController(CommunityService community) {
		this.community = community;
	}

	@RequirePermission(CommunityPermissions.POSTS_READ)
	@GetMapping("/cohorts/{cohortId}")
	public CommunityResponse get(@PathVariable UUID cohortId) {
		return CommunityResponse.of(community.get(CurrentUser.require(), cohortId));
	}
}
