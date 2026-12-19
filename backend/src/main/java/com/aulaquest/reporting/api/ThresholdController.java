package com.aulaquest.reporting.api;

import java.util.List;
import java.util.UUID;

import com.aulaquest.platform.spi.security.RequirePermission;
import com.aulaquest.reporting.api.dto.ThresholdRequest;
import com.aulaquest.reporting.api.dto.ThresholdResponse;
import com.aulaquest.reporting.application.ThresholdService;
import com.aulaquest.reporting.domain.ReportingPermissions;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Los umbrales de alertas de la organización. Solo el administrador. */
@RestController
@RequestMapping("/api/v1/reporting/alert-thresholds")
public class ThresholdController {

	private final ThresholdService thresholds;

	public ThresholdController(ThresholdService thresholds) {
		this.thresholds = thresholds;
	}

	@RequirePermission(ReportingPermissions.ALERTS_MANAGE)
	@GetMapping
	public List<ThresholdResponse> list() {
		return thresholds.list().stream().map(ThresholdResponse::of).toList();
	}

	@RequirePermission(ReportingPermissions.ALERTS_MANAGE)
	@PostMapping
	public ResponseEntity<ThresholdResponse> create(@RequestBody ThresholdRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ThresholdResponse.of(thresholds.create(request.input())));
	}

	@RequirePermission(ReportingPermissions.ALERTS_MANAGE)
	@GetMapping("/{id}")
	public ThresholdResponse get(@PathVariable UUID id) {
		return ThresholdResponse.of(thresholds.get(id));
	}

	@RequirePermission(ReportingPermissions.ALERTS_MANAGE)
	@PutMapping("/{id}")
	public ThresholdResponse update(@PathVariable UUID id, @RequestBody ThresholdRequest request) {
		return ThresholdResponse.of(thresholds.update(id, request.input()));
	}

	@RequirePermission(ReportingPermissions.ALERTS_MANAGE)
	@DeleteMapping("/{id}")
	public ResponseEntity<Void> delete(@PathVariable UUID id) {
		thresholds.delete(id);
		return ResponseEntity.noContent().build();
	}
}
