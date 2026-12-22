package com.aulaquest.ai.api;

import java.time.LocalDate;
import java.util.List;

import com.aulaquest.ai.api.dto.UsageDayResponse;
import com.aulaquest.ai.application.UsageService;
import com.aulaquest.ai.domain.AiAccess;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** El consumo de IA de la organización. */
@RestController
@RequestMapping("/api/v1/ai/usage")
public class UsageController {

	private final UsageService usage;

	public UsageController(UsageService usage) {
		this.usage = usage;
	}

	@RequirePermission(AiAccess.USAGE_READ)
	@GetMapping
	public List<UsageDayResponse> usage(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
		return usage.between(from, to).stream().map(UsageDayResponse::of).toList();
	}
}
