package com.aulaquest.chat.api;

import java.util.UUID;

import com.aulaquest.chat.api.dto.HideRequest;
import com.aulaquest.chat.api.dto.ReportRequest;
import com.aulaquest.chat.api.dto.ResolveReportRequest;
import com.aulaquest.chat.application.MessageDetails;
import com.aulaquest.chat.application.ChatModerationService;
import com.aulaquest.chat.application.ModerationActionDetails;
import com.aulaquest.chat.application.ReportDetails;
import com.aulaquest.chat.domain.ChatPermissions;
import com.aulaquest.chat.domain.ReportStatus;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Reportar un mensaje de la sala de una cohorte, y lo que hace el personal con los reportes y los mensajes. */
@RestController
@RequestMapping("/api/v1/chat")
public class ChatModerationController {

	private final ChatModerationService moderation;

	public ChatModerationController(ChatModerationService moderation) {
		this.moderation = moderation;
	}

	@RequirePermission(ChatPermissions.ROOMS_USE)
	@PostMapping("/messages/{messageId}/reports")
	public ResponseEntity<ReportDetails> report(@PathVariable UUID messageId, @RequestBody ReportRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(moderation.report(CurrentUser.require(), messageId, request.reason(), request.comment()));
	}

	/** Los reportes de la cohorte; sin {@code status}, los pendientes. */
	@RequirePermission(ChatPermissions.MODERATION_WRITE)
	@GetMapping("/cohorts/{cohortId}/reports")
	public PageResponse<ReportDetails> reports(@PathVariable UUID cohortId,
			@RequestParam(required = false) ReportStatus status, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return moderation.reports(CurrentUser.require(), cohortId, status, page, size);
	}

	/** El registro de moderación de la cohorte, con el motivo de cada acción. */
	@RequirePermission(ChatPermissions.MODERATION_WRITE)
	@GetMapping("/cohorts/{cohortId}/moderation-actions")
	public PageResponse<ModerationActionDetails> history(@PathVariable UUID cohortId,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return moderation.history(CurrentUser.require(), cohortId, page, size);
	}

	@RequirePermission(ChatPermissions.MODERATION_WRITE)
	@PostMapping("/reports/{reportId}/resolve")
	public ReportDetails resolve(@PathVariable UUID reportId, @RequestBody ResolveReportRequest request) {
		return moderation.resolve(CurrentUser.require(), reportId, request.status(), request.notes());
	}

	@RequirePermission(ChatPermissions.MODERATION_WRITE)
	@PostMapping("/messages/{messageId}/hide")
	public MessageDetails hide(@PathVariable UUID messageId, @RequestBody HideRequest request) {
		return moderation.hide(CurrentUser.require(), messageId, request.reason());
	}

	@RequirePermission(ChatPermissions.MODERATION_WRITE)
	@PostMapping("/messages/{messageId}/restore")
	public MessageDetails restore(@PathVariable UUID messageId) {
		return moderation.restore(CurrentUser.require(), messageId);
	}
}
