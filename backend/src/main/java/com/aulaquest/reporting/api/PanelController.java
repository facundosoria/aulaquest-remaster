package com.aulaquest.reporting.api;

import java.util.UUID;

import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import com.aulaquest.reporting.api.dto.CohortPanelResponse;
import com.aulaquest.reporting.application.CohortPanelService;
import com.aulaquest.reporting.domain.ReportingPermissions;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** El panel del docente: cómo va cada alumno de una cohorte. */
@RestController
@RequestMapping("/api/v1/reporting")
public class PanelController {

	private final CohortPanelService panels;

	public PanelController(CohortPanelService panels) {
		this.panels = panels;
	}

	/** El permiso dice que puede ver paneles; en cuál, su papel en la cohorte. */
	@RequirePermission(ReportingPermissions.REPORTS_READ)
	@GetMapping("/cohorts/{cohortId}/panel")
	public CohortPanelResponse panel(@PathVariable UUID cohortId) {
		return CohortPanelResponse.of(panels.panel(CurrentUser.require(), cohortId));
	}
}
