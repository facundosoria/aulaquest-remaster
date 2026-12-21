package com.aulaquest.community.api;

import java.util.UUID;

import com.aulaquest.community.api.dto.ReportRequest;
import com.aulaquest.community.api.dto.ResolveReportRequest;
import com.aulaquest.community.application.ModerationDetails.ReportResult;
import com.aulaquest.community.application.ReportService;
import com.aulaquest.community.domain.CommunityPermissions;
import com.aulaquest.community.domain.ReportStatus;
import com.aulaquest.community.domain.TargetType;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Los reportes: cualquier miembro reporta; quien modera los lista y los resuelve. */
@RestController
@RequestMapping("/api/v1/community")
public class ReportController {

	private final ReportService reports;

	public ReportController(ReportService reports) {
		this.reports = reports;
	}

	@RequirePermission(CommunityPermissions.POSTS_WRITE)
	@PostMapping("/posts/{postId}/reports")
	@ResponseStatus(HttpStatus.CREATED)
	public ReportResult reportPost(@PathVariable UUID postId, @RequestBody ReportRequest request) {
		return reports.report(CurrentUser.require(), TargetType.POST, postId, request.reason(), request.description());
	}

	@RequirePermission(CommunityPermissions.POSTS_WRITE)
	@PostMapping("/answers/{answerId}/reports")
	@ResponseStatus(HttpStatus.CREATED)
	public ReportResult reportAnswer(@PathVariable UUID answerId, @RequestBody ReportRequest request) {
		return reports.report(CurrentUser.require(), TargetType.ANSWER, answerId, request.reason(),
				request.description());
	}

	@RequirePermission(CommunityPermissions.POSTS_WRITE)
	@PostMapping("/comments/{commentId}/reports")
	@ResponseStatus(HttpStatus.CREATED)
	public ReportResult reportComment(@PathVariable UUID commentId, @RequestBody ReportRequest request) {
		return reports.report(CurrentUser.require(), TargetType.COMMENT, commentId, request.reason(),
				request.description());
	}

	@RequirePermission(CommunityPermissions.MODERATION_WRITE)
	@GetMapping("/cohorts/{cohortId}/reports")
	public PageResponse<ReportResult> list(@PathVariable UUID cohortId,
			@RequestParam(required = false) ReportStatus status, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(reports.list(CurrentUser.require(), cohortId, status, page, size), item -> item);
	}

	@RequirePermission(CommunityPermissions.MODERATION_WRITE)
	@PostMapping("/reports/{reportId}/resolve")
	public ReportResult resolve(@PathVariable UUID reportId, @RequestBody ResolveReportRequest request) {
		return reports.resolve(CurrentUser.require(), reportId, request.status(), request.notes());
	}
}
