package com.aulaquest.ai.api;

import java.util.UUID;

import com.aulaquest.ai.api.dto.TutorMessageRequest;
import com.aulaquest.ai.api.dto.TutorMessageResponse;
import com.aulaquest.ai.api.dto.TutorReplyResponse;
import com.aulaquest.ai.application.TutorService;
import com.aulaquest.ai.domain.AiAccess;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** El tutor del intento práctico: el alumno dueño le escribe y ve su conversación. La respuesta es texto. */
@RestController
@RequestMapping("/api/v1/ai/tutor/attempts/{attemptId}/messages")
public class TutorController {

	private final TutorService tutor;

	public TutorController(TutorService tutor) {
		this.tutor = tutor;
	}

	@RequirePermission(AiAccess.TUTOR_USE)
	@PostMapping
	public TutorReplyResponse send(@PathVariable UUID attemptId, @RequestBody TutorMessageRequest request) {
		return TutorReplyResponse.of(tutor.send(CurrentUser.require().accountId(), attemptId, request.message()));
	}

	@RequirePermission(AiAccess.TUTOR_USE)
	@GetMapping
	public PageResponse<TutorMessageResponse> conversation(@PathVariable UUID attemptId,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(tutor.conversation(CurrentUser.require().accountId(), attemptId, page, size),
				TutorMessageResponse::of);
	}
}
