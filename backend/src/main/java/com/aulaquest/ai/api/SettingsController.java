package com.aulaquest.ai.api;

import com.aulaquest.ai.api.dto.SettingsRequest;
import com.aulaquest.ai.api.dto.SettingsResponse;
import com.aulaquest.ai.application.SettingsService;
import com.aulaquest.ai.domain.AiAccess;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Los ajustes de IA de la organización: prenderla y sus topes. El proveedor y la clave no se cambian por acá. */
@RestController
@RequestMapping("/api/v1/ai/settings")
public class SettingsController {

	private final SettingsService settings;

	public SettingsController(SettingsService settings) {
		this.settings = settings;
	}

	@RequirePermission(AiAccess.SETTINGS_MANAGE)
	@GetMapping
	public SettingsResponse get() {
		return SettingsResponse.of(settings.get());
	}

	@RequirePermission(AiAccess.SETTINGS_MANAGE)
	@PutMapping
	public SettingsResponse update(@RequestBody SettingsRequest request) {
		return SettingsResponse.of(settings.update(CurrentUser.require().accountId(), request.input()));
	}
}
