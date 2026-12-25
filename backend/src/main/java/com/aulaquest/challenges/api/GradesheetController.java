package com.aulaquest.challenges.api;

import java.util.UUID;

import com.aulaquest.challenges.api.dto.GradesheetResponse;
import com.aulaquest.challenges.application.GradesheetService;
import com.aulaquest.challenges.domain.ChallengesPermissions;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** La planilla de la cohorte para el personal y la fila propia del alumno. */
@RestController
@RequestMapping("/api/v1/challenges/cohorts/{cohortId}/grades")
public class GradesheetController {

	private final GradesheetService gradesheet;

	public GradesheetController(GradesheetService gradesheet) {
		this.gradesheet = gradesheet;
	}

	@RequirePermission(ChallengesPermissions.RESULTS_READ)
	@GetMapping
	public GradesheetResponse ofCohort(@PathVariable UUID cohortId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return GradesheetResponse.of(gradesheet.ofCohort(CurrentUser.require(), cohortId, page, size));
	}

	@RequirePermission(ChallengesPermissions.ATTEMPTS_SELF)
	@GetMapping("/me")
	public GradesheetResponse.Row mine(@PathVariable UUID cohortId) {
		return GradesheetResponse.Row.of(gradesheet.mine(CurrentUser.require(), cohortId));
	}
}
