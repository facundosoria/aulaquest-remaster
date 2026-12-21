package com.aulaquest.chat.api;

import java.util.List;
import java.util.UUID;

import com.aulaquest.chat.api.dto.ReadRequest;
import com.aulaquest.chat.api.dto.SendMessageRequest;
import com.aulaquest.chat.api.dto.UnreadResponse;
import com.aulaquest.chat.application.MessageDetails;
import com.aulaquest.chat.application.MessageService;
import com.aulaquest.chat.application.ReadService;
import com.aulaquest.chat.domain.ChatPermissions;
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

/** Los mensajes de una sala: mandar, pedirlos por número y marcar hasta dónde se leyó. */
@RestController
@RequestMapping("/api/v1/chat/rooms/{roomId}")
public class MessageController {

	private final MessageService messages;
	private final ReadService reads;

	public MessageController(MessageService messages, ReadService reads) {
		this.messages = messages;
		this.reads = reads;
	}

	@RequirePermission(ChatPermissions.ROOMS_USE)
	@GetMapping("/messages")
	public List<MessageDetails> list(@PathVariable UUID roomId, @RequestParam(required = false) Long after,
			@RequestParam(required = false) Long before, @RequestParam(required = false) Integer limit) {
		return messages.list(CurrentUser.require(), roomId, after, before, limit);
	}

	/** 201 con el mensaje nuevo; 200 con el que ya existía si el id propio se repite con el mismo texto. */
	@RequirePermission(ChatPermissions.ROOMS_USE)
	@PostMapping("/messages")
	public ResponseEntity<MessageDetails> send(@PathVariable UUID roomId, @RequestBody SendMessageRequest request) {
		MessageService.Sent sent = messages.send(CurrentUser.require(), roomId, request.clientMessageId(), request.body());
		return ResponseEntity.status(sent.created() ? HttpStatus.CREATED : HttpStatus.OK).body(sent.message());
	}

	@RequirePermission(ChatPermissions.ROOMS_USE)
	@PostMapping("/read")
	public UnreadResponse read(@PathVariable UUID roomId, @RequestBody ReadRequest request) {
		return new UnreadResponse(reads.markRead(CurrentUser.require(), roomId, request.seq()));
	}
}
