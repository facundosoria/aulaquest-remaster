package com.aulaquest.grading.api;

import java.util.List;

import com.aulaquest.grading.application.GradingAccess;
import com.aulaquest.grading.application.GradingStaffService;
import com.aulaquest.grading.application.GradingStaffService.JobSummary;
import com.aulaquest.grading.application.GradingStaffService.ProfileSummary;
import com.aulaquest.grading.spi.JobStatus;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** El API del personal ({@code grading/plan.md}, "API del personal"). */
@RestController
@RequestMapping("/api/v1/grading")
class GradingController {

	private final GradingStaffService staff;

	GradingController(GradingStaffService staff) {
		this.staff = staff;
	}

	@GetMapping("/profiles")
	@RequirePermission(GradingAccess.PROFILES_READ)
	List<ProfileSummary> profiles() {
		return staff.profiles();
	}

	/** {@code status} solo por su nombre: otro valor, o un número, es 400. */
	@GetMapping("/jobs")
	@RequirePermission(GradingAccess.JOBS_READ_ALL)
	PageResponse<JobSummary> jobs(@RequestParam(required = false) JobStatus status,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return staff.jobs(status, page, size);
	}
}
