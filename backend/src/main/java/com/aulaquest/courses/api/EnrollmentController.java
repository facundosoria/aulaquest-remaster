package com.aulaquest.courses.api;

import java.util.List;
import java.util.UUID;

import com.aulaquest.courses.api.dto.EnrollRequest;
import com.aulaquest.courses.api.dto.EnrollmentResponse;
import com.aulaquest.courses.api.dto.FinalStatusesRequest;
import com.aulaquest.courses.api.dto.FinalStatusesResponse;
import com.aulaquest.courses.api.dto.ListedEnrollmentResponse;
import com.aulaquest.courses.api.dto.ReasonRequest;
import com.aulaquest.courses.application.AvailableCohort;
import com.aulaquest.courses.application.EnrollmentService;
import com.aulaquest.courses.domain.CoursesPermissions;
import com.aulaquest.courses.domain.EnrollmentStatus;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Las inscripciones: las del alumno y las de una cohorte, para sus docentes. */
@RestController
@RequestMapping("/api/v1/courses")
public class EnrollmentController {

	private final EnrollmentService enrollments;

	public EnrollmentController(EnrollmentService enrollments) {
		this.enrollments = enrollments;
	}

	@RequirePermission(CoursesPermissions.ENROLLMENTS_SELF)
	@PostMapping("/enrollments")
	public ResponseEntity<EnrollmentResponse> enroll(@RequestBody EnrollRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(EnrollmentResponse.of(
				enrollments.enroll(CurrentUser.require(), request.invitationCode(), request.studentNumber())));
	}

	@RequirePermission(CoursesPermissions.ENROLLMENTS_SELF)
	@GetMapping("/enrollments/me")
	public List<EnrollmentResponse> mine() {
		return enrollments.mine(CurrentUser.require()).stream().map(EnrollmentResponse::of).toList();
	}

	/** Las cohortes en cuya lista está y todavía no confirmó. */
	@RequirePermission(CoursesPermissions.ENROLLMENTS_SELF)
	@GetMapping("/enrollments/available")
	public List<AvailableCohort> available() {
		return enrollments.available(CurrentUser.require());
	}

	@RequirePermission(CoursesPermissions.ENROLLMENTS_READ)
	@GetMapping("/cohorts/{id}/enrollments")
	public PageResponse<ListedEnrollmentResponse> list(@PathVariable UUID id,
			@RequestParam(required = false) EnrollmentStatus status,
			@RequestParam(defaultValue = "false") boolean withdrawn, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(enrollments.list(CurrentUser.require(), id, status, withdrawn, page, size),
				ListedEnrollmentResponse::of);
	}

	/** La condición final de un lote de alumnos validados de la cohorte: todo el lote o nada. */
	@RequirePermission(CoursesPermissions.ENROLLMENTS_WRITE)
	@PutMapping("/cohorts/{id}/final-statuses")
	public FinalStatusesResponse recordFinalStatuses(@PathVariable UUID id, @RequestBody FinalStatusesRequest request) {
		return FinalStatusesResponse.of(enrollments.recordFinalStatuses(CurrentUser.require(), id, request.entries()));
	}

	@RequirePermission(CoursesPermissions.ENROLLMENTS_WRITE)
	@PostMapping("/enrollments/{id}/approve")
	public EnrollmentResponse approve(@PathVariable UUID id, @RequestBody ReasonRequest request) {
		return EnrollmentResponse.of(enrollments.approve(CurrentUser.require(), id, request.reason()));
	}

	@RequirePermission(CoursesPermissions.ENROLLMENTS_WRITE)
	@PostMapping("/enrollments/{id}/reject")
	public EnrollmentResponse reject(@PathVariable UUID id, @RequestBody ReasonRequest request) {
		return EnrollmentResponse.of(enrollments.reject(CurrentUser.require(), id, request.reason()));
	}

	@RequirePermission(CoursesPermissions.ENROLLMENTS_WRITE)
	@PostMapping("/enrollments/{id}/withdraw")
	public EnrollmentResponse withdraw(@PathVariable UUID id, @RequestBody ReasonRequest request) {
		return EnrollmentResponse.of(enrollments.withdraw(CurrentUser.require(), id, request.reason()));
	}

	/** Deshace un retiro. */
	@RequirePermission(CoursesPermissions.ENROLLMENTS_WRITE)
	@PostMapping("/enrollments/{id}/reactivate")
	public EnrollmentResponse reactivate(@PathVariable UUID id) {
		return EnrollmentResponse.of(enrollments.reactivate(CurrentUser.require(), id));
	}
}
