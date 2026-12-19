package com.aulaquest.challenges.api;

import java.util.UUID;

import com.aulaquest.challenges.api.dto.ChallengeRequest;
import com.aulaquest.challenges.api.dto.ChallengeResponse;
import com.aulaquest.challenges.application.ChallengeService;
import com.aulaquest.challenges.domain.ChallengesPermissions;
import com.aulaquest.challenges.spi.ChallengeStatus;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.Authenticated;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Los desafíos de una cohorte. Ver lo comparten el personal y el alumno, con permisos distintos: el
 * endpoint pide una sesión y {@code ChallengesAccess} decide.
 */
@RestController
@RequestMapping("/api/v1/challenges")
public class ChallengeController {

	private final ChallengeService challenges;

	public ChallengeController(ChallengeService challenges) {
		this.challenges = challenges;
	}

	@Authenticated
	@GetMapping("/cohorts/{cohortId}/challenges")
	public PageResponse<ChallengeResponse> list(@PathVariable UUID cohortId,
			@RequestParam(required = false) ChallengeStatus status, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(challenges.list(CurrentUser.require(), cohortId, status, page, size),
				ChallengeResponse::of);
	}

	@RequirePermission(ChallengesPermissions.CHALLENGES_WRITE)
	@PostMapping("/cohorts/{cohortId}/challenges")
	@ResponseStatus(HttpStatus.CREATED)
	public ChallengeResponse create(@PathVariable UUID cohortId, @RequestBody ChallengeRequest request) {
		return ChallengeResponse.of(challenges.create(CurrentUser.require(), cohortId, request.input()));
	}

	@Authenticated
	@GetMapping("/challenges/{challengeId}")
	public ChallengeResponse get(@PathVariable UUID challengeId) {
		return ChallengeResponse.of(challenges.get(CurrentUser.require(), challengeId));
	}

	@RequirePermission(ChallengesPermissions.CHALLENGES_WRITE)
	@PatchMapping("/challenges/{challengeId}")
	public ChallengeResponse edit(@PathVariable UUID challengeId, @RequestBody ChallengeRequest request) {
		return ChallengeResponse.of(challenges.edit(CurrentUser.require(), challengeId, request.input()));
	}

	@RequirePermission(ChallengesPermissions.CHALLENGES_WRITE)
	@PostMapping("/challenges/{challengeId}/publish")
	public ChallengeResponse publish(@PathVariable UUID challengeId) {
		return ChallengeResponse.of(challenges.publish(CurrentUser.require(), challengeId));
	}

	@RequirePermission(ChallengesPermissions.CHALLENGES_WRITE)
	@PostMapping("/challenges/{challengeId}/archive")
	public ChallengeResponse archive(@PathVariable UUID challengeId) {
		return ChallengeResponse.of(challenges.archive(CurrentUser.require(), challengeId));
	}
}
