package com.aulaquest.challenges.api;

import java.util.List;
import java.util.UUID;

import com.aulaquest.challenges.api.dto.AnnulmentRequest;
import com.aulaquest.challenges.api.dto.CorrectionRequest;
import com.aulaquest.challenges.api.dto.CorrectionResponse;
import com.aulaquest.challenges.api.dto.RevisionResponse;
import com.aulaquest.challenges.application.GradeCorrector;
import com.aulaquest.challenges.application.GradeHistory;
import com.aulaquest.challenges.domain.ChallengesPermissions;
import com.aulaquest.platform.spi.security.Authenticated;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Corregir la nota de un intento o anularlo, con vista previa, y su historial. */
@RestController
@RequestMapping("/api/v1/challenges")
public class CorrectionController {

	private final GradeCorrector corrector;
	private final GradeHistory history;

	public CorrectionController(GradeCorrector corrector, GradeHistory history) {
		this.corrector = corrector;
		this.history = history;
	}

	/** Con {@code preview=true} contesta lo que pasaría y no cambia nada. */
	@RequirePermission(ChallengesPermissions.RESULTS_CORRECT)
	@PostMapping("/attempts/{attemptId}/corrections")
	public CorrectionResponse correct(@PathVariable UUID attemptId, @RequestParam(defaultValue = "false") boolean preview,
			@RequestBody CorrectionRequest request) {
		return CorrectionResponse.of(preview
				? corrector.preview(CurrentUser.require(), attemptId, request.command())
				: corrector.correct(CurrentUser.require(), attemptId, request.command()));
	}

	/** Con {@code preview=true} contesta lo que pasaría y no cambia nada. */
	@RequirePermission(ChallengesPermissions.RESULTS_CORRECT)
	@PostMapping("/attempts/{attemptId}/annulment")
	public CorrectionResponse annul(@PathVariable UUID attemptId, @RequestParam(defaultValue = "false") boolean preview,
			@RequestBody AnnulmentRequest request) {
		return CorrectionResponse.of(preview
				? corrector.previewAnnulment(CurrentUser.require(), attemptId, request.command())
				: corrector.annul(CurrentUser.require(), attemptId, request.command()));
	}

	/** El dueño, o el personal con papel en la cohorte. */
	@Authenticated
	@GetMapping("/attempts/{attemptId}/revisions")
	public List<RevisionResponse> revisions(@PathVariable UUID attemptId) {
		return history.of(CurrentUser.require(), attemptId).stream().map(RevisionResponse::of).toList();
	}
}
