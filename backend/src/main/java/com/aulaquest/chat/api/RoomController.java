package com.aulaquest.chat.api;

import java.util.UUID;

import com.aulaquest.chat.application.ReadService;
import com.aulaquest.chat.application.RoomDetails;
import com.aulaquest.chat.application.RoomService;
import com.aulaquest.chat.domain.ChatPermissions;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Las salas de quien pide, la de una cohorte y lo que le falta leer. */
@RestController
@RequestMapping("/api/v1/chat")
public class RoomController {

	private final RoomService rooms;
	private final ReadService reads;

	public RoomController(RoomService rooms, ReadService reads) {
		this.rooms = rooms;
		this.reads = reads;
	}

	@RequirePermission(ChatPermissions.ROOMS_USE)
	@GetMapping("/rooms")
	public PageResponse<RoomDetails> list(@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return rooms.list(CurrentUser.require(), page, size);
	}

	@RequirePermission(ChatPermissions.ROOMS_USE)
	@GetMapping("/cohorts/{cohortId}/room")
	public RoomDetails cohortRoom(@PathVariable UUID cohortId) {
		return rooms.cohortRoom(CurrentUser.require(), cohortId);
	}

	@RequirePermission(ChatPermissions.ROOMS_USE)
	@GetMapping("/rooms/{roomId}")
	public RoomDetails room(@PathVariable UUID roomId) {
		return rooms.room(CurrentUser.require(), roomId);
	}

	@RequirePermission(ChatPermissions.ROOMS_USE)
	@GetMapping("/unread")
	public ReadService.Unread unread() {
		return reads.unread(CurrentUser.require());
	}
}
