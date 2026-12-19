package com.aulaquest.courses.api;

import java.util.List;
import java.util.UUID;

import com.aulaquest.courses.api.dto.CohortCreateRequest;
import com.aulaquest.courses.api.dto.CohortResponse;
import com.aulaquest.courses.api.dto.CohortUpdateRequest;
import com.aulaquest.courses.api.dto.InvitationCodeRequest;
import com.aulaquest.courses.api.dto.ProfessorRequest;
import com.aulaquest.courses.api.dto.ProfessorResponse;
import com.aulaquest.courses.api.dto.RoleRequest;
import com.aulaquest.courses.application.CohortArchiveService;
import com.aulaquest.courses.application.CohortService;
import com.aulaquest.courses.domain.CoursesPermissions;
import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Las cohortes. El permiso de cada endpoint dice qué acción se puede intentar; en qué cohorte, lo
 * decide el servicio con el papel de quien pide.
 */
@RestController
@RequestMapping("/api/v1/courses/cohorts")
public class CohortController {

	private final CohortService cohorts;
	private final CohortArchiveService archives;

	public CohortController(CohortService cohorts, CohortArchiveService archives) {
		this.cohorts = cohorts;
		this.archives = archives;
	}

	@RequirePermission(CoursesPermissions.COHORTS_READ)
	@GetMapping
	public PageResponse<CohortResponse> list(@RequestParam(required = false) CohortStatus status,
			@RequestParam(required = false) UUID courseBaseId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(cohorts.list(CurrentUser.require(), status, courseBaseId, page, size), CohortResponse::of);
	}

	@RequirePermission(CoursesPermissions.COHORTS_READ)
	@GetMapping("/{id}")
	public CohortResponse get(@PathVariable UUID id) {
		return CohortResponse.of(cohorts.get(CurrentUser.require(), id));
	}

	@RequirePermission(CoursesPermissions.COHORTS_CREATE)
	@PostMapping
	public ResponseEntity<CohortResponse> create(@RequestBody CohortCreateRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(CohortResponse.of(cohorts.create(CurrentUser.require(), request.toInput())));
	}

	@RequirePermission(CoursesPermissions.COHORTS_WRITE)
	@PatchMapping("/{id}")
	public CohortResponse update(@PathVariable UUID id, @RequestBody CohortUpdateRequest request) {
		return CohortResponse.of(cohorts.update(CurrentUser.require(), id, request.toChanges()));
	}

	@RequirePermission(CoursesPermissions.COHORTS_WRITE)
	@PostMapping("/{id}/activate")
	public CohortResponse activate(@PathVariable UUID id) {
		return CohortResponse.of(cohorts.activate(CurrentUser.require(), id));
	}

	/** Lo puede hacer quien tiene papel con escritura en la cohorte, o el administrador en cualquiera. */
	@RequirePermission(CoursesPermissions.COHORTS_WRITE)
	@PostMapping("/{id}/archive")
	public CohortResponse archive(@PathVariable UUID id) {
		return CohortResponse.of(archives.archive(CurrentUser.require(), id));
	}

	@RequirePermission(CoursesPermissions.COHORTS_WRITE)
	@DeleteMapping("/{id}")
	public ResponseEntity<Void> delete(@PathVariable UUID id) {
		cohorts.delete(CurrentUser.require(), id);
		return ResponseEntity.noContent().build();
	}

	@RequirePermission(CoursesPermissions.COHORTS_WRITE)
	@PostMapping("/{id}/invitation-code")
	public CohortResponse regenerateCode(@PathVariable UUID id) {
		return CohortResponse.of(cohorts.regenerateCode(CurrentUser.require(), id));
	}

	@RequirePermission(CoursesPermissions.COHORTS_WRITE)
	@PutMapping("/{id}/invitation-code")
	public CohortResponse changeCode(@PathVariable UUID id, @RequestBody InvitationCodeRequest request) {
		return CohortResponse.of(cohorts.changeCode(CurrentUser.require(), id, request.code()));
	}

	@RequirePermission(CoursesPermissions.COHORTS_READ)
	@GetMapping("/{id}/professors")
	public List<ProfessorResponse> professors(@PathVariable UUID id) {
		return cohorts.professors(CurrentUser.require(), id).stream().map(ProfessorResponse::of).toList();
	}

	@RequirePermission(CoursesPermissions.COHORTS_WRITE)
	@PostMapping("/{id}/professors")
	public ResponseEntity<ProfessorResponse> assign(@PathVariable UUID id, @RequestBody ProfessorRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(ProfessorResponse.of(cohorts.assign(CurrentUser.require(), id, request.toAssignment())));
	}

	@RequirePermission(CoursesPermissions.COHORTS_WRITE)
	@PatchMapping("/{id}/professors/{accountId}")
	public ProfessorResponse changeRole(@PathVariable UUID id, @PathVariable UUID accountId,
			@RequestBody RoleRequest request) {
		return ProfessorResponse.of(cohorts.changeRole(CurrentUser.require(), id, accountId, request.role()));
	}

	@RequirePermission(CoursesPermissions.COHORTS_WRITE)
	@DeleteMapping("/{id}/professors/{accountId}")
	public ResponseEntity<Void> unassign(@PathVariable UUID id, @PathVariable UUID accountId) {
		cohorts.unassign(CurrentUser.require(), id, accountId);
		return ResponseEntity.noContent().build();
	}
}
