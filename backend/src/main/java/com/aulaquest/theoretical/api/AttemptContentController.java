package com.aulaquest.theoretical.api;

import java.util.List;
import java.util.UUID;

import com.aulaquest.platform.spi.json.BrokenTextMessage;
import com.aulaquest.platform.spi.security.AllowedForOpenAttempt;
import com.aulaquest.platform.spi.security.Authenticated;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import com.aulaquest.theoretical.api.dto.AnswerRequest;
import com.aulaquest.theoretical.api.dto.AnswerResponse;
import com.aulaquest.theoretical.api.dto.AttemptQuestionResponse;
import com.aulaquest.theoretical.api.dto.ReviewResponse;
import com.aulaquest.theoretical.application.AttemptContentService;
import com.aulaquest.theoretical.domain.TheoreticalPermissions;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Las preguntas de un intento, sus respuestas y la revisión. Abrir y entregar son de {@code challenges}. Lo que
 * lleva preguntas sale con {@code Cache-Control: no-store} ({@code th/controllers/AttemptController.java:203-218}).
 */
@RestController
@RequestMapping("/api/v1/theoretical/attempts/{attemptId}")
public class AttemptContentController {

	private final AttemptContentService attempts;

	public AttemptContentController(AttemptContentService attempts) {
		this.attempts = attempts;
	}

	@RequirePermission(TheoreticalPermissions.ATTEMPTS_SELF)
	@AllowedForOpenAttempt("attemptId")
	@GetMapping("/questions")
	public ResponseEntity<List<AttemptQuestionResponse>> questions(@PathVariable UUID attemptId) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(attempts
				.questions(CurrentUser.require(), attemptId).stream().map(AttemptQuestionResponse::of).toList());
	}

	@RequirePermission(TheoreticalPermissions.ATTEMPTS_SELF)
	@AllowedForOpenAttempt("attemptId")
	@PutMapping("/answers/{position}")
	@BrokenTextMessage("La respuesta tiene un carácter cortado (por ejemplo, medio emoji). Borralo o escribilo de nuevo y "
			+ "guardá otra vez.")
	public AnswerResponse answer(@PathVariable UUID attemptId, @PathVariable int position,
			@RequestBody AnswerRequest request) {
		AttemptContentService.SavedAnswer saved = attempts.save(CurrentUser.require(), attemptId, position,
				request.answer());
		return new AnswerResponse(saved.position(), saved.savedAt());
	}

	/** El dueño o el personal con papel: lo decide el servicio. */
	@Authenticated
	@GetMapping("/review")
	public ResponseEntity<ReviewResponse> review(@PathVariable UUID attemptId) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(ReviewResponse.of(attempts.review(CurrentUser.require(), attemptId)));
	}
}
