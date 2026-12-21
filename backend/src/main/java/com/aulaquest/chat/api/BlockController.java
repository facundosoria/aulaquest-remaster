package com.aulaquest.chat.api;

import java.util.List;
import java.util.UUID;

import com.aulaquest.chat.application.BlockDetails;
import com.aulaquest.chat.application.BlockService;
import com.aulaquest.chat.domain.ChatPermissions;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** A quién bloqueó quien pide: verlos, bloquear y desbloquear. Cada cuenta toca solo los suyos. */
@RestController
@RequestMapping("/api/v1/chat/blocks")
public class BlockController {

	private final BlockService blocks;

	public BlockController(BlockService blocks) {
		this.blocks = blocks;
	}

	@RequirePermission(ChatPermissions.ROOMS_USE)
	@GetMapping
	public List<BlockDetails> list() {
		return blocks.list(CurrentUser.require());
	}

	@RequirePermission(ChatPermissions.ROOMS_USE)
	@PutMapping("/{accountId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void block(@PathVariable UUID accountId) {
		blocks.block(CurrentUser.require(), accountId);
	}

	@RequirePermission(ChatPermissions.ROOMS_USE)
	@DeleteMapping("/{accountId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void unblock(@PathVariable UUID accountId) {
		blocks.unblock(CurrentUser.require(), accountId);
	}
}
