package com.aulaquest.theoretical.api;

import java.util.UUID;

import com.aulaquest.platform.spi.security.Authenticated;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import com.aulaquest.theoretical.api.dto.CompositionRequest;
import com.aulaquest.theoretical.api.dto.CompositionResponse;
import com.aulaquest.theoretical.application.CompositionService;
import com.aulaquest.theoretical.domain.TheoreticalPermissions;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** La composición de un desafío teórico. */
@RestController
@RequestMapping("/api/v1/theoretical")
public class CompositionController {

	private final CompositionService compositions;

	public CompositionController(CompositionService compositions) {
		this.compositions = compositions;
	}

	/** El docente con papel o el administrador (dos permisos distintos): lo decide {@code TheoreticalAccess}. */
	@Authenticated
	@GetMapping("/challenges/{challengeId}/composition")
	public CompositionResponse get(@PathVariable UUID challengeId) {
		return CompositionResponse.of(compositions.get(CurrentUser.require(), challengeId));
	}

	@RequirePermission(TheoreticalPermissions.COMPOSITIONS_WRITE)
	@PutMapping("/challenges/{challengeId}/composition")
	public CompositionResponse put(@PathVariable UUID challengeId, @RequestBody CompositionRequest request) {
		return CompositionResponse.of(compositions.put(CurrentUser.require(), challengeId, request.input()));
	}
}
