package com.aulaquest.community.api;

import java.util.UUID;

import com.aulaquest.community.api.dto.BodyRequest;
import com.aulaquest.community.api.dto.VoteRequest;
import com.aulaquest.community.application.AnswerService;
import com.aulaquest.community.application.ThreadDetails.AcceptDetails;
import com.aulaquest.community.application.ThreadDetails.AnswerDetails;
import com.aulaquest.community.application.ThreadDetails.VoteDetails;
import com.aulaquest.community.application.VoteService;
import com.aulaquest.community.domain.CommunityPermissions;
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

/** Las respuestas de una publicación: verlas, responder, editar, borrar, votar y aceptar. */
@RestController
@RequestMapping("/api/v1/community")
public class AnswerController {

	private final AnswerService answers;
	private final VoteService votes;

	public AnswerController(AnswerService answers, VoteService votes) {
		this.answers = answers;
		this.votes = votes;
	}

	@RequirePermission(CommunityPermissions.POSTS_READ)
	@GetMapping("/posts/{postId}/answers")
	public PageResponse<AnswerDetails> list(@PathVariable UUID postId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(answers.list(CurrentUser.require(), postId, page, size), item -> item);
	}

	@RequirePermission(CommunityPermissions.POSTS_WRITE)
	@PostMapping("/posts/{postId}/answers")
	@ResponseStatus(HttpStatus.CREATED)
	public AnswerDetails create(@PathVariable UUID postId, @RequestBody BodyRequest request) {
		return answers.create(CurrentUser.require(), postId, request.body());
	}

	@RequirePermission(CommunityPermissions.POSTS_WRITE)
	@PatchMapping("/answers/{answerId}")
	public AnswerDetails update(@PathVariable UUID answerId, @RequestBody BodyRequest request) {
		return answers.update(CurrentUser.require(), answerId, request.body());
	}

	@RequirePermission(CommunityPermissions.POSTS_WRITE)
	@DeleteMapping("/answers/{answerId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable UUID answerId) {
		answers.delete(CurrentUser.require(), answerId);
	}

	@RequirePermission(CommunityPermissions.POSTS_WRITE)
	@PutMapping("/answers/{answerId}/vote")
	public VoteDetails vote(@PathVariable UUID answerId, @RequestBody VoteRequest request) {
		return votes.voteOnAnswer(CurrentUser.require(), answerId, request.value());
	}

	@RequirePermission(CommunityPermissions.POSTS_WRITE)
	@PostMapping("/answers/{answerId}/accept")
	public AcceptDetails accept(@PathVariable UUID answerId) {
		return answers.accept(CurrentUser.require(), answerId);
	}
}
