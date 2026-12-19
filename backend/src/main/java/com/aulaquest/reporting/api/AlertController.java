package com.aulaquest.reporting.api;

import java.util.List;
import java.util.UUID;

import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import com.aulaquest.reporting.api.dto.AlertResponse;
import com.aulaquest.reporting.application.AlertEvaluator;
import com.aulaquest.reporting.application.AlertService;
import com.aulaquest.reporting.domain.ReportingPermissions;
import com.aulaquest.reporting.domain.alert.AlertStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Las alertas: verlas (administrador y docente), evaluarlas ya y cerrarlas a mano (administrador). */
@RestController
@RequestMapping("/api/v1/reporting/alerts")
public class AlertController {

	private final AlertService alerts;
	private final AlertEvaluator evaluator;

	public AlertController(AlertService alerts, AlertEvaluator evaluator) {
		this.alerts = alerts;
		this.evaluator = evaluator;
	}

	/** El docente ve las de sus cohortes; el administrador, todas. La más nueva primero. */
	@RequirePermission(ReportingPermissions.ALERTS_READ)
	@GetMapping
	public PageResponse<AlertResponse> list(@RequestParam(required = false) AlertStatus status,
			@RequestParam(required = false) UUID cohortId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(alerts.list(CurrentUser.require(), status, cohortId, page, size), AlertResponse::of);
	}

	/** Evalúa ya los umbrales de la organización; devuelve las alertas que se abrieron, actualizaron o cerraron. */
	@RequirePermission(ReportingPermissions.ALERTS_MANAGE)
	@PostMapping("/evaluate")
	public List<AlertResponse> evaluate() {
		return evaluator.evaluateOrganization().stream().map(AlertResponse::of).toList();
	}

	@RequirePermission(ReportingPermissions.ALERTS_MANAGE)
	@PostMapping("/{id}/resolve")
	public AlertResponse resolve(@PathVariable UUID id) {
		return AlertResponse.of(alerts.resolve(id));
	}
}
