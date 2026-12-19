package com.aulaquest.administration.api;

import java.util.List;

import com.aulaquest.administration.api.dto.ChangeSettingRequest;
import com.aulaquest.administration.api.dto.SettingResponse;
import com.aulaquest.administration.application.SettingService;
import com.aulaquest.administration.domain.AdministrationPermissions;
import com.aulaquest.platform.spi.security.Authenticated;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Los ajustes de la organización de quien pregunta. Los lee cualquiera con sesión: el front los necesita para mostrar. */
@RestController
@RequestMapping("/api/v1/administration/settings")
public class SettingController {

	private final SettingService settings;

	public SettingController(SettingService settings) {
		this.settings = settings;
	}

	@Authenticated
	@GetMapping
	public List<SettingResponse> list() {
		return settings.list().stream().map(SettingResponse::of).toList();
	}

	@RequirePermission(AdministrationPermissions.SETTINGS_WRITE)
	@PutMapping("/{key}")
	public SettingResponse change(@PathVariable String key, @RequestBody ChangeSettingRequest request) {
		return SettingResponse.of(settings.change(key, request.value(), CurrentUser.require().accountId()));
	}
}
