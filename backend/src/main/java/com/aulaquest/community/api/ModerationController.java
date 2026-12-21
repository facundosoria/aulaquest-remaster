package com.aulaquest.community.api;

import java.util.UUID;

import com.aulaquest.community.api.dto.ModerationRequest;
import com.aulaquest.community.application.ModerationDetails.ActionEntry;
import com.aulaquest.community.application.ModerationDetails.ActionResult;
import com.aulaquest.community.application.ModerationDetails.ValidationResult;
import com.aulaquest.community.application.ModerationService;
import com.aulaquest.community.domain.CommunityPermissions;
import com.aulaquest.community.domain.TargetType;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * La moderación del personal: ocultar y restaurar, cerrar, bloquear, el sello docente y el registro. El permiso es
 * una puerta gruesa; quién modera de verdad lo decide el papel en la cohorte ({@code CommunityStanding}).
 */
@RestController
@RequestMapping("/api/v1/community")
public class ModerationController {

	private final ModerationService moderation;

	public ModerationController(ModerationService moderation) {
		this.moderation = moderation;
	}

	@RequirePermission(CommunityPermissions.MODERATION_WRITE)
	@PostMapping("/posts/{postId}/moderation")
	public ActionResult moderatePost(@PathVariable UUID postId, @RequestBody ModerationRequest request) {
		return moderation.moderate(CurrentUser.require(), TargetType.POST, postId, request.action(), request.reason());
	}

	@RequirePermission(CommunityPermissions.MODERATION_WRITE)
	@PostMapping("/answers/{answerId}/moderation")
	public ActionResult moderateAnswer(@PathVariable UUID answerId, @RequestBody ModerationRequest request) {
		return moderation.moderate(CurrentUser.require(), TargetType.ANSWER, answerId, request.action(),
				request.reason());
	}

	@RequirePermission(CommunityPermissions.MODERATION_WRITE)
	@PostMapping("/comments/{commentId}/moderation")
	public ActionResult moderateComment(@PathVariable UUID commentId, @RequestBody ModerationRequest request) {
		return moderation.moderate(CurrentUser.require(), TargetType.COMMENT, commentId, request.action(),
				request.reason());
	}

	@RequirePermission(CommunityPermissions.MODERATION_WRITE)
	@PostMapping("/posts/{postId}/validation")
	public ValidationResult validatePost(@PathVariable UUID postId) {
		return moderation.validate(CurrentUser.require(), TargetType.POST, postId, true);
	}

	@RequirePermission(CommunityPermissions.MODERATION_WRITE)
	@DeleteMapping("/posts/{postId}/validation")
	public ValidationResult unvalidatePost(@PathVariable UUID postId) {
		return moderation.validate(CurrentUser.require(), TargetType.POST, postId, false);
	}

	@RequirePermission(CommunityPermissions.MODERATION_WRITE)
	@PostMapping("/answers/{answerId}/validation")
	public ValidationResult validateAnswer(@PathVariable UUID answerId) {
		return moderation.validate(CurrentUser.require(), TargetType.ANSWER, answerId, true);
	}

	@RequirePermission(CommunityPermissions.MODERATION_WRITE)
	@DeleteMapping("/answers/{answerId}/validation")
	public ValidationResult unvalidateAnswer(@PathVariable UUID answerId) {
		return moderation.validate(CurrentUser.require(), TargetType.ANSWER, answerId, false);
	}

	@RequirePermission(CommunityPermissions.MODERATION_READ)
	@GetMapping("/cohorts/{cohortId}/moderation-actions")
	public PageResponse<ActionEntry> actions(@PathVariable UUID cohortId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(moderation.actions(CurrentUser.require(), cohortId, page, size), item -> item);
	}
}
