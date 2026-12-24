package com.aulaquest.courses.api;

import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

import com.aulaquest.courses.application.RosterEntryView;
import com.aulaquest.courses.application.RosterImport;
import com.aulaquest.courses.application.RosterService;
import com.aulaquest.courses.domain.CoursesPermissions;
import com.aulaquest.courses.domain.RosterStatus;
import com.aulaquest.courses.domain.rules.RosterCsv;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** La lista (padrón) de una cohorte. */
@RestController
@RequestMapping("/api/v1/courses/cohorts/{id}/roster")
public class RosterController {

	private final RosterService roster;

	public RosterController(RosterService roster) {
		this.roster = roster;
	}

	/** El cuerpo es el archivo. Se lee hasta un byte más del tope: alcanza para saber que se pasa. */
	@RequirePermission(CoursesPermissions.ROSTER_WRITE)
	@PostMapping(path = "/import", consumes = "text/csv")
	public RosterImport importFile(@PathVariable UUID id, @RequestParam(defaultValue = "false") boolean dryRun,
			InputStream body) throws IOException {
		return roster.importFile(CurrentUser.require(), id, body.readNBytes(RosterCsv.MAX_BYTES + 1), dryRun);
	}

	@RequirePermission(CoursesPermissions.ENROLLMENTS_READ)
	@GetMapping
	public PageResponse<RosterEntryView> list(@PathVariable UUID id,
			@RequestParam(required = false) RosterStatus status, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(roster.list(CurrentUser.require(), id, status, page, size), view -> view);
	}
}
