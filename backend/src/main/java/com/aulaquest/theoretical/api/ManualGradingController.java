package com.aulaquest.theoretical.api;

import java.util.UUID;

import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.Authenticated;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import com.aulaquest.theoretical.api.dto.GradingRequest;
import com.aulaquest.theoretical.api.dto.GradingResponse;
import com.aulaquest.theoretical.api.dto.GradingSummaryResponse;
import com.aulaquest.theoretical.application.ManualGradingService;
import com.aulaquest.theoretical.application.PendingGrading;
import com.aulaquest.theoretical.application.PendingGradingService;
import com.aulaquest.theoretical.domain.TheoreticalPermissions;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** La corrección manual de las abiertas. El permiso dice que corrige; en qué cohorte, su papel. */
@RestController
@RequestMapping("/api/v1/theoretical")
public class ManualGradingController {

	private final ManualGradingService gradings;

	private final PendingGradingService pending;

	public ManualGradingController(ManualGradingService gradings, PendingGradingService pending) {
		this.gradings = gradings;
		this.pending = pending;
	}

	/** El personal con papel o el administrador (dos permisos distintos): lo decide {@code TheoreticalAccess}. */
	@Authenticated
	@GetMapping("/cohorts/{cohortId}/gradings")
	public PageResponse<GradingSummaryResponse> list(@PathVariable UUID cohortId,
			@RequestParam(required = false) UUID challengeId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		PageResponse<PendingGrading> found = pending.list(CurrentUser.require(), cohortId, challengeId, page, size);
		return new PageResponse<>(found.items().stream().map(GradingSummaryResponse::of).toList(), found.page(),
				found.size(), found.totalItems());
	}

	@RequirePermission(TheoreticalPermissions.ATTEMPTS_GRADE)
	@PutMapping("/attempts/{attemptId}/grading")
	public GradingResponse grade(@PathVariable UUID attemptId, @RequestBody GradingRequest request) {
		return new GradingResponse(attemptId, gradings.grade(CurrentUser.require(), attemptId, request.input()));
	}
}
