package com.aulaquest.courses.api;

import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

import com.aulaquest.courses.api.dto.InvitationsQueued;
import com.aulaquest.courses.api.dto.RosterEntryRequest;
import com.aulaquest.courses.api.dto.RosterInvitationsRequest;
import com.aulaquest.courses.application.RosterEntryView;
import com.aulaquest.courses.application.RosterImport;
import com.aulaquest.courses.application.RosterService;
import com.aulaquest.courses.domain.CoursesPermissions;
import com.aulaquest.courses.domain.RosterStatus;
import com.aulaquest.courses.domain.rules.RosterCsv;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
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

	@RequirePermission(CoursesPermissions.ROSTER_WRITE)
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public RosterEntryView add(@PathVariable UUID id, @RequestBody RosterEntryRequest request) {
		return roster.add(CurrentUser.require(), id, request.email(), request.firstNames(), request.lastNames(),
				request.studentNumber());
	}

	/** Sin cuerpo o sin {@code entryIds}, todos los que nunca se invitaron. Los correos salen después, de a poco. */
	@RequirePermission(CoursesPermissions.ROSTER_WRITE)
	@PostMapping("/invitations")
	@ResponseStatus(HttpStatus.ACCEPTED)
	public InvitationsQueued invite(@PathVariable UUID id, @RequestBody(required = false) RosterInvitationsRequest request) {
		return new InvitationsQueued(
				roster.invite(CurrentUser.require(), id, request == null ? null : request.entryIds()));
	}

	@RequirePermission(CoursesPermissions.ROSTER_WRITE)
	@DeleteMapping("/{entryId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable UUID id, @PathVariable UUID entryId) {
		roster.delete(CurrentUser.require(), id, entryId);
	}

	@RequirePermission(CoursesPermissions.ENROLLMENTS_READ)
	@GetMapping
	public PageResponse<RosterEntryView> list(@PathVariable UUID id,
			@RequestParam(required = false) RosterStatus status, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(roster.list(CurrentUser.require(), id, status, page, size), view -> view);
	}
}
