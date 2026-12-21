package com.aulaquest.community.api;

import java.util.List;
import java.util.UUID;

import com.aulaquest.community.api.dto.PostRequest;
import com.aulaquest.community.api.dto.VoteRequest;
import com.aulaquest.community.application.PostService;
import com.aulaquest.community.application.ThreadDetails.PostDetails;
import com.aulaquest.community.application.ThreadDetails.PostSummaryDetails;
import com.aulaquest.community.application.ThreadDetails.VoteDetails;
import com.aulaquest.community.application.VoteService;
import com.aulaquest.community.domain.CommunityPermissions;
import com.aulaquest.community.domain.FeedTab;
import com.aulaquest.community.domain.TagCount;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Las publicaciones de la comunidad de una cohorte: el listado, el hilo, publicar, editar, borrar y votar. */
@RestController
@RequestMapping("/api/v1/community")
public class PostController {

	private final PostService posts;
	private final VoteService votes;

	public PostController(PostService posts, VoteService votes) {
		this.posts = posts;
		this.votes = votes;
	}

	@RequirePermission(CommunityPermissions.POSTS_READ)
	@GetMapping("/cohorts/{cohortId}/tags")
	public List<TagCount> tags(@PathVariable UUID cohortId) {
		return posts.tags(CurrentUser.require(), cohortId);
	}

	@RequirePermission(CommunityPermissions.POSTS_READ)
	@GetMapping("/cohorts/{cohortId}/posts")
	public PageResponse<PostSummaryDetails> feed(@PathVariable UUID cohortId, @RequestParam(required = false) UUID forumId,
			@RequestParam(required = false) String tag, @RequestParam(required = false) FeedTab tab,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(posts.feed(CurrentUser.require(), cohortId, forumId, tag, tab, page, size), item -> item);
	}

	@RequirePermission(CommunityPermissions.POSTS_WRITE)
	@PostMapping("/forums/{forumId}/posts")
	@ResponseStatus(HttpStatus.CREATED)
	public PostDetails create(@PathVariable UUID forumId, @RequestBody PostRequest request) {
		return posts.create(CurrentUser.require(), forumId, request.input());
	}

	@RequirePermission(CommunityPermissions.POSTS_READ)
	@GetMapping("/posts/{postId}")
	public PostDetails get(@PathVariable UUID postId) {
		return posts.get(CurrentUser.require(), postId);
	}

	@RequirePermission(CommunityPermissions.POSTS_WRITE)
	@PatchMapping("/posts/{postId}")
	public PostDetails update(@PathVariable UUID postId, @RequestBody PostRequest request) {
		return posts.update(CurrentUser.require(), postId, request.input());
	}

	@RequirePermission(CommunityPermissions.POSTS_WRITE)
	@DeleteMapping("/posts/{postId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable UUID postId) {
		posts.delete(CurrentUser.require(), postId);
	}

	@RequirePermission(CommunityPermissions.POSTS_WRITE)
	@PutMapping("/posts/{postId}/vote")
	public VoteDetails vote(@PathVariable UUID postId, @RequestBody VoteRequest request) {
		return votes.voteOnPost(CurrentUser.require(), postId, request.value());
	}
}
