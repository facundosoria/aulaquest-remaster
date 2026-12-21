package com.aulaquest.community.api;

import java.util.UUID;

import com.aulaquest.community.api.dto.BodyRequest;
import com.aulaquest.community.application.CommentService;
import com.aulaquest.community.application.ThreadDetails.CommentDetails;
import com.aulaquest.community.domain.CommunityPermissions;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Los comentarios de una publicación o de una respuesta: comentar, editar y borrar lo propio. */
@RestController
@RequestMapping("/api/v1/community")
public class CommentController {

	private final CommentService comments;

	public CommentController(CommentService comments) {
		this.comments = comments;
	}

	@RequirePermission(CommunityPermissions.POSTS_WRITE)
	@PostMapping("/posts/{postId}/comments")
	@ResponseStatus(HttpStatus.CREATED)
	public CommentDetails commentOnPost(@PathVariable UUID postId, @RequestBody BodyRequest request) {
		return comments.commentOnPost(CurrentUser.require(), postId, request.body());
	}

	@RequirePermission(CommunityPermissions.POSTS_WRITE)
	@PostMapping("/answers/{answerId}/comments")
	@ResponseStatus(HttpStatus.CREATED)
	public CommentDetails commentOnAnswer(@PathVariable UUID answerId, @RequestBody BodyRequest request) {
		return comments.commentOnAnswer(CurrentUser.require(), answerId, request.body());
	}

	@RequirePermission(CommunityPermissions.POSTS_WRITE)
	@PatchMapping("/comments/{commentId}")
	public CommentDetails update(@PathVariable UUID commentId, @RequestBody BodyRequest request) {
		return comments.update(CurrentUser.require(), commentId, request.body());
	}

	@RequirePermission(CommunityPermissions.POSTS_WRITE)
	@DeleteMapping("/comments/{commentId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable UUID commentId) {
		comments.delete(CurrentUser.require(), commentId);
	}
}
