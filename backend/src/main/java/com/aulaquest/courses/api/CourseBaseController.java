package com.aulaquest.courses.api;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.courses.api.dto.CourseBaseRequest;
import com.aulaquest.courses.api.dto.CourseBaseResponse;
import com.aulaquest.courses.application.CourseBaseService;
import com.aulaquest.courses.domain.CoursesPermissions;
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

/** Las materias de la organización de quien pregunta. */
@RestController
@RequestMapping("/api/v1/courses/course-bases")
public class CourseBaseController {

	private final CourseBaseService courseBases;

	public CourseBaseController(CourseBaseService courseBases) {
		this.courseBases = courseBases;
	}

	@RequirePermission(CoursesPermissions.COURSE_BASES_READ)
	@GetMapping
	public PageResponse<CourseBaseResponse> list(@RequestParam Optional<Boolean> active,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(courseBases.list(active, page, size), CourseBaseResponse::of);
	}

	@RequirePermission(CoursesPermissions.COURSE_BASES_READ)
	@GetMapping("/{id}")
	public CourseBaseResponse get(@PathVariable UUID id) {
		return CourseBaseResponse.of(courseBases.get(id));
	}

	@RequirePermission(CoursesPermissions.COURSE_BASES_WRITE)
	@PostMapping
	public ResponseEntity<CourseBaseResponse> create(@RequestBody CourseBaseRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(CourseBaseResponse.of(courseBases.create(request.toInput(), CurrentUser.require().accountId())));
	}

	@RequirePermission(CoursesPermissions.COURSE_BASES_WRITE)
	@PutMapping("/{id}")
	public CourseBaseResponse update(@PathVariable UUID id, @RequestBody CourseBaseRequest request) {
		return CourseBaseResponse.of(courseBases.update(id, request.toInput(), CurrentUser.require().accountId()));
	}

	@RequirePermission(CoursesPermissions.COURSE_BASES_WRITE)
	@PostMapping("/{id}/activate")
	public CourseBaseResponse activate(@PathVariable UUID id) {
		return CourseBaseResponse.of(courseBases.activate(id, CurrentUser.require().accountId()));
	}

	@RequirePermission(CoursesPermissions.COURSE_BASES_WRITE)
	@PostMapping("/{id}/deactivate")
	public CourseBaseResponse deactivate(@PathVariable UUID id) {
		return CourseBaseResponse.of(courseBases.deactivate(id, CurrentUser.require().accountId()));
	}
}
