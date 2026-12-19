package com.aulaquest.theoretical.api;

import java.util.UUID;

import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import com.aulaquest.theoretical.api.dto.QuestionRequest;
import com.aulaquest.theoretical.api.dto.QuestionResponse;
import com.aulaquest.theoretical.application.QuestionService;
import com.aulaquest.theoretical.domain.TheoreticalPermissions;
import com.aulaquest.theoretical.domain.rules.QuestionType;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** El banco de preguntas de una cohorte. El permiso dice qué puede hacer; en qué cohorte, su papel. */
@RestController
@RequestMapping("/api/v1/theoretical")
public class QuestionController {

	private final QuestionService questions;

	public QuestionController(QuestionService questions) {
		this.questions = questions;
	}

	@RequirePermission(TheoreticalPermissions.QUESTIONS_READ)
	@GetMapping("/cohorts/{cohortId}/questions")
	public PageResponse<QuestionResponse> list(@PathVariable UUID cohortId,
			@RequestParam(required = false) QuestionType type, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(questions.list(CurrentUser.require(), cohortId, type, page, size), QuestionResponse::of);
	}

	@RequirePermission(TheoreticalPermissions.QUESTIONS_WRITE)
	@PostMapping("/cohorts/{cohortId}/questions")
	@ResponseStatus(HttpStatus.CREATED)
	public QuestionResponse create(@PathVariable UUID cohortId, @RequestBody QuestionRequest request) {
		return QuestionResponse.of(questions.create(CurrentUser.require(), cohortId, request.input()));
	}

	@RequirePermission(TheoreticalPermissions.QUESTIONS_READ)
	@GetMapping("/questions/{questionId}")
	public QuestionResponse get(@PathVariable UUID questionId) {
		return QuestionResponse.of(questions.get(CurrentUser.require(), questionId));
	}

	@RequirePermission(TheoreticalPermissions.QUESTIONS_WRITE)
	@PutMapping("/questions/{questionId}")
	public QuestionResponse update(@PathVariable UUID questionId, @RequestBody QuestionRequest request) {
		return QuestionResponse.of(questions.update(CurrentUser.require(), questionId, request.input()));
	}

	@RequirePermission(TheoreticalPermissions.QUESTIONS_WRITE)
	@DeleteMapping("/questions/{questionId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable UUID questionId) {
		questions.delete(CurrentUser.require(), questionId);
	}
}
