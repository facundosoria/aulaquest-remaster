package com.aulaquest.theoretical.api;

import java.util.UUID;

import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import com.aulaquest.theoretical.api.dto.GradingRequest;
import com.aulaquest.theoretical.api.dto.GradingResponse;
import com.aulaquest.theoretical.application.ManualGradingService;
import com.aulaquest.theoretical.domain.TheoreticalPermissions;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** La corrección manual de las abiertas. El permiso dice que corrige; en qué cohorte, su papel. */
@RestController
@RequestMapping("/api/v1/theoretical")
public class ManualGradingController {

	private final ManualGradingService gradings;

	public ManualGradingController(ManualGradingService gradings) {
		this.gradings = gradings;
	}

	@RequirePermission(TheoreticalPermissions.ATTEMPTS_GRADE)
	@PutMapping("/attempts/{attemptId}/grading")
	public GradingResponse grade(@PathVariable UUID attemptId, @RequestBody GradingRequest request) {
		return new GradingResponse(attemptId, gradings.grade(CurrentUser.require(), attemptId, request.input()));
	}
}
