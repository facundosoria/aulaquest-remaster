package com.aulaquest.challenges.api;

import java.util.List;
import java.util.UUID;

import com.aulaquest.challenges.api.dto.ResultResponse;
import com.aulaquest.challenges.application.ResultService;
import com.aulaquest.challenges.domain.ChallengesPermissions;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Los resultados por alumno: los de un desafío para el personal y los propios del alumno. */
@RestController
@RequestMapping("/api/v1/challenges")
public class ResultController {

	private final ResultService results;

	public ResultController(ResultService results) {
		this.results = results;
	}

	@RequirePermission(ChallengesPermissions.RESULTS_READ)
	@GetMapping("/challenges/{challengeId}/results")
	public PageResponse<ResultResponse> ofChallenge(@PathVariable UUID challengeId,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(results.ofChallenge(CurrentUser.require(), challengeId, page, size), ResultResponse::of);
	}

	@RequirePermission(ChallengesPermissions.ATTEMPTS_SELF)
	@GetMapping("/cohorts/{cohortId}/results/me")
	public List<ResultResponse> mine(@PathVariable UUID cohortId) {
		return results.mine(CurrentUser.require(), cohortId).stream().map(ResultResponse::of).toList();
	}
}
