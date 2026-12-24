package com.aulaquest.courses.api;

import java.util.UUID;

import com.aulaquest.courses.api.dto.LinkRequest;
import com.aulaquest.courses.application.ContentService;
import com.aulaquest.courses.application.ContentView;
import com.aulaquest.courses.domain.CoursesPermissions;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Los contenidos de una sección. Se leen con ella: acá solo se escriben. */
@RestController
@RequestMapping("/api/v1/courses")
public class ContentController {

	private final ContentService contents;

	public ContentController(ContentService contents) {
		this.contents = contents;
	}

	@RequirePermission(CoursesPermissions.CONTENTS_WRITE)
	@PostMapping("/sections/{sectionId}/links")
	public ResponseEntity<ContentView> addLink(@PathVariable UUID sectionId, @RequestBody LinkRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(contents.addLink(CurrentUser.require(), sectionId,
				request.title(), request.description(), request.url()));
	}

	@RequirePermission(CoursesPermissions.CONTENTS_WRITE)
	@PutMapping("/contents/{id}")
	public ContentView update(@PathVariable UUID id, @RequestBody LinkRequest request) {
		return contents.update(CurrentUser.require(), id, request.title(), request.description(), request.url(),
				request.version());
	}

	@RequirePermission(CoursesPermissions.CONTENTS_WRITE)
	@DeleteMapping("/contents/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable UUID id) {
		contents.delete(CurrentUser.require(), id);
	}
}
