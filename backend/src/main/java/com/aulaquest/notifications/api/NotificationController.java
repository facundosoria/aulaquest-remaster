package com.aulaquest.notifications.api;

import java.util.UUID;

import com.aulaquest.notifications.api.dto.NotificationResponse;
import com.aulaquest.notifications.api.dto.ReadAllResponse;
import com.aulaquest.notifications.api.dto.UnreadCountResponse;
import com.aulaquest.notifications.application.NotificationService;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.Authenticated;
import com.aulaquest.platform.spi.security.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** La campana: cualquier cuenta con sesión, solo sus propios avisos. No hay permisos nuevos. */
@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

	private final NotificationService notifications;

	public NotificationController(NotificationService notifications) {
		this.notifications = notifications;
	}

	@Authenticated
	@GetMapping
	public PageResponse<NotificationResponse> list(@RequestParam(defaultValue = "false") boolean unreadOnly,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(notifications.list(CurrentUser.require(), unreadOnly, page, size),
				NotificationResponse::of);
	}

	@Authenticated
	@GetMapping("/unread-count")
	public UnreadCountResponse unreadCount() {
		return new UnreadCountResponse(notifications.unreadCount(CurrentUser.require()));
	}

	@Authenticated
	@PostMapping("/{id}/read")
	public NotificationResponse markRead(@PathVariable UUID id) {
		return NotificationResponse.of(notifications.markRead(CurrentUser.require(), id));
	}

	@Authenticated
	@PostMapping("/read-all")
	public ReadAllResponse markAllRead() {
		return new ReadAllResponse(notifications.markAllRead(CurrentUser.require()));
	}
}
