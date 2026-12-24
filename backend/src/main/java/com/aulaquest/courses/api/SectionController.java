package com.aulaquest.courses.api;

import java.util.List;
import java.util.UUID;

import com.aulaquest.courses.api.dto.OrderRequest;
import com.aulaquest.courses.api.dto.SectionRequest;
import com.aulaquest.courses.application.SectionService;
import com.aulaquest.courses.application.SectionView;
import com.aulaquest.courses.domain.CoursesPermissions;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Las secciones del material. La lista tiene tope (100), por eso no se pagina. */
@RestController
@RequestMapping("/api/v1/courses")
public class SectionController {

	private final SectionService sections;

	public SectionController(SectionService sections) {
		this.sections = sections;
	}

	@RequirePermission(CoursesPermissions.CONTENTS_READ)
	@GetMapping("/cohorts/{cohortId}/sections")
	public List<SectionView> list(@PathVariable UUID cohortId) {
		return sections.list(CurrentUser.require(), cohortId);
	}

	@RequirePermission(CoursesPermissions.CONTENTS_READ)
	@GetMapping("/sections/{id}")
	public SectionView get(@PathVariable UUID id) {
		return sections.get(CurrentUser.require(), id);
	}

	@RequirePermission(CoursesPermissions.CONTENTS_WRITE)
	@PostMapping("/cohorts/{cohortId}/sections")
	public ResponseEntity<SectionView> create(@PathVariable UUID cohortId, @RequestBody SectionRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(
				sections.create(CurrentUser.require(), cohortId, request.title(), request.description()));
	}

	@RequirePermission(CoursesPermissions.CONTENTS_WRITE)
	@PutMapping("/sections/{id}")
	public SectionView update(@PathVariable UUID id, @RequestBody SectionRequest request) {
		return sections.update(CurrentUser.require(), id, request.title(), request.description(), request.visible(),
				request.version());
	}

	@RequirePermission(CoursesPermissions.CONTENTS_WRITE)
	@PutMapping("/cohorts/{cohortId}/sections/order")
	public List<SectionView> reorder(@PathVariable UUID cohortId, @RequestBody OrderRequest request) {
		return sections.reorder(CurrentUser.require(), cohortId, request.ids());
	}

	@RequirePermission(CoursesPermissions.CONTENTS_WRITE)
	@PutMapping("/sections/{id}/contents/order")
	public SectionView reorderContents(@PathVariable UUID id, @RequestBody OrderRequest request) {
		return sections.reorderContents(CurrentUser.require(), id, request.ids());
	}

	@RequirePermission(CoursesPermissions.CONTENTS_WRITE)
	@DeleteMapping("/sections/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable UUID id) {
		sections.delete(CurrentUser.require(), id);
	}
}
