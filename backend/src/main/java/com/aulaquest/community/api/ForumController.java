package com.aulaquest.community.api;

import java.util.List;
import java.util.UUID;

import com.aulaquest.community.api.dto.ForumOrderRequest;
import com.aulaquest.community.api.dto.ForumRequest;
import com.aulaquest.community.api.dto.ForumResponse;
import com.aulaquest.community.application.ForumService;
import com.aulaquest.community.domain.CommunityPermissions;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Los foros de una cohorte: los ve cualquier miembro y los arma quien modera. */
@RestController
@RequestMapping("/api/v1/community")
public class ForumController {

	private final ForumService forums;

	public ForumController(ForumService forums) {
		this.forums = forums;
	}

	@RequirePermission(CommunityPermissions.POSTS_READ)
	@GetMapping("/cohorts/{cohortId}/forums")
	public List<ForumResponse> list(@PathVariable UUID cohortId) {
		return forums.list(CurrentUser.require(), cohortId).stream().map(ForumResponse::of).toList();
	}

	@RequirePermission(CommunityPermissions.FORUMS_WRITE)
	@PostMapping("/cohorts/{cohortId}/forums")
	@ResponseStatus(HttpStatus.CREATED)
	public ForumResponse create(@PathVariable UUID cohortId, @RequestBody ForumRequest request) {
		return ForumResponse.of(forums.create(CurrentUser.require(), cohortId, request.input()));
	}

	@RequirePermission(CommunityPermissions.FORUMS_WRITE)
	@PatchMapping("/forums/{forumId}")
	public ForumResponse update(@PathVariable UUID forumId, @RequestBody ForumRequest request) {
		return ForumResponse.of(forums.update(CurrentUser.require(), forumId, request.input()));
	}

	@RequirePermission(CommunityPermissions.FORUMS_WRITE)
	@PutMapping("/cohorts/{cohortId}/forums/order")
	public List<ForumResponse> reorder(@PathVariable UUID cohortId, @RequestBody ForumOrderRequest request) {
		return forums.reorder(CurrentUser.require(), cohortId, request.forumIds()).stream().map(ForumResponse::of).toList();
	}

	@RequirePermission(CommunityPermissions.FORUMS_WRITE)
	@PostMapping("/forums/{forumId}/archive")
	public ForumResponse archive(@PathVariable UUID forumId) {
		return ForumResponse.of(forums.archive(CurrentUser.require(), forumId));
	}
}
