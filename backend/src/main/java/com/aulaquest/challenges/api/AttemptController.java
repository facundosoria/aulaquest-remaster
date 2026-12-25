package com.aulaquest.challenges.api;

import java.util.List;
import java.util.UUID;

import com.aulaquest.challenges.api.dto.AttemptResponse;
import com.aulaquest.challenges.application.AttemptService;
import com.aulaquest.challenges.application.OpenedAttempt;
import com.aulaquest.challenges.domain.ChallengesPermissions;
import com.aulaquest.platform.spi.security.AllowedForOpenAttempt;
import com.aulaquest.platform.spi.security.Authenticated;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Los intentos: abrir (201) o retomar (200), entregar y ver. */
@RestController
@RequestMapping("/api/v1/challenges")
public class AttemptController {

	private final AttemptService attempts;

	public AttemptController(AttemptService attempts) {
		this.attempts = attempts;
	}

	@RequirePermission(ChallengesPermissions.ATTEMPTS_SELF)
	@PostMapping("/challenges/{challengeId}/attempts")
	public ResponseEntity<AttemptResponse> open(@PathVariable UUID challengeId) {
		OpenedAttempt opened = attempts.open(CurrentUser.require(), challengeId);
		return ResponseEntity.status(opened.created() ? HttpStatus.CREATED : HttpStatus.OK)
				.body(AttemptResponse.of(opened.attempt()));
	}

	@RequirePermission(ChallengesPermissions.ATTEMPTS_SELF)
	@GetMapping("/challenges/{challengeId}/attempts/me")
	public List<AttemptResponse> mine(@PathVariable UUID challengeId) {
		return attempts.mine(CurrentUser.require(), challengeId).stream().map(AttemptResponse::of).toList();
	}

	/** El dueño, o el personal con papel en la cohorte: lo decide {@code ChallengesAccess}. */
	@Authenticated
	@AllowedForOpenAttempt("attemptId")
	@GetMapping("/attempts/{attemptId}")
	public AttemptResponse get(@PathVariable UUID attemptId) {
		return AttemptResponse.of(attempts.get(CurrentUser.require(), attemptId));
	}

	@RequirePermission(ChallengesPermissions.ATTEMPTS_SELF)
	@AllowedForOpenAttempt("attemptId")
	@PostMapping("/attempts/{attemptId}/submit")
	public AttemptResponse submit(@PathVariable UUID attemptId) {
		return AttemptResponse.of(attempts.submit(CurrentUser.require(), attemptId));
	}
}
