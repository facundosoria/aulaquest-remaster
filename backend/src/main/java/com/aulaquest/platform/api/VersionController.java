package com.aulaquest.platform.api;

import com.aulaquest.platform.api.dto.VersionResponse;
import com.aulaquest.platform.application.VersionService;
import com.aulaquest.platform.domain.BuildVersion;
import com.aulaquest.platform.spi.security.PublicEndpoint;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class VersionController {

	private final VersionService versionService;

	public VersionController(VersionService versionService) {
		this.versionService = versionService;
	}

	@PublicEndpoint
	@GetMapping("/api/v1/version")
	public VersionResponse version() {
		BuildVersion current = versionService.current();
		return new VersionResponse(current.application(), current.version());
	}
}
