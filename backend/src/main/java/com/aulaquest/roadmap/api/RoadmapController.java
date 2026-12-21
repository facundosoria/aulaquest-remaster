package com.aulaquest.roadmap.api;

import java.util.UUID;

import com.aulaquest.platform.spi.security.Authenticated;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import com.aulaquest.roadmap.api.dto.NodeRequest;
import com.aulaquest.roadmap.api.dto.RoadmapResponse;
import com.aulaquest.roadmap.api.dto.RoadmapResponse.NodeResponse;
import com.aulaquest.roadmap.api.dto.RoadmapResponse.SectionResponse;
import com.aulaquest.roadmap.api.dto.SectionRequest;
import com.aulaquest.roadmap.api.dto.StudentRoadmapResponse;
import com.aulaquest.roadmap.application.ProgressService;
import com.aulaquest.roadmap.application.RoadmapStructureService;
import com.aulaquest.roadmap.domain.RoadmapPermissions;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * La estructura del camino de una cohorte y el camino de un alumno. El permiso de cada endpoint es el más chico que puede dar acceso; el papel
 * en la cohorte (o {@code roadmap.roadmaps.manage-all}) lo decide {@code RoadmapAccess}.
 */
@RestController
@RequestMapping("/api/v1/roadmap")
public class RoadmapController {

	private final RoadmapStructureService structure;
	private final ProgressService progress;

	public RoadmapController(RoadmapStructureService structure, ProgressService progress) {
		this.structure = structure;
		this.progress = progress;
	}

	@RequirePermission(RoadmapPermissions.ROADMAPS_READ)
	@GetMapping("/cohorts/{cohortId}/roadmap")
	public RoadmapResponse view(@PathVariable UUID cohortId) {
		return RoadmapResponse.of(structure.view(CurrentUser.require(), cohortId));
	}

	@RequirePermission(RoadmapPermissions.ROADMAPS_WRITE)
	@PostMapping("/cohorts/{cohortId}/roadmap/sections")
	@ResponseStatus(HttpStatus.CREATED)
	public SectionResponse createSection(@PathVariable UUID cohortId, @RequestBody SectionRequest request) {
		return SectionResponse.of(structure.createSection(CurrentUser.require(), cohortId, request.input()));
	}

	@RequirePermission(RoadmapPermissions.ROADMAPS_WRITE)
	@PutMapping("/sections/{sectionId}")
	public SectionResponse replaceSection(@PathVariable UUID sectionId, @RequestBody SectionRequest request) {
		return SectionResponse.of(structure.replaceSection(CurrentUser.require(), sectionId, request.input()));
	}

	@RequirePermission(RoadmapPermissions.ROADMAPS_WRITE)
	@DeleteMapping("/sections/{sectionId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteSection(@PathVariable UUID sectionId) {
		structure.deleteSection(CurrentUser.require(), sectionId);
	}

	@RequirePermission(RoadmapPermissions.ROADMAPS_WRITE)
	@PostMapping("/sections/{sectionId}/nodes")
	@ResponseStatus(HttpStatus.CREATED)
	public NodeResponse createNode(@PathVariable UUID sectionId, @RequestBody NodeRequest request) {
		return NodeResponse.of(structure.createNode(CurrentUser.require(), sectionId, request.input()));
	}

	@RequirePermission(RoadmapPermissions.ROADMAPS_WRITE)
	@PutMapping("/nodes/{nodeId}")
	public NodeResponse replaceNode(@PathVariable UUID nodeId, @RequestBody NodeRequest request) {
		return NodeResponse.of(structure.replaceNode(CurrentUser.require(), nodeId, request.input()));
	}

	@RequirePermission(RoadmapPermissions.ROADMAPS_WRITE)
	@DeleteMapping("/nodes/{nodeId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteNode(@PathVariable UUID nodeId) {
		structure.deleteNode(CurrentUser.require(), nodeId);
	}

	@RequirePermission(RoadmapPermissions.PROGRESS_SELF)
	@GetMapping("/cohorts/{cohortId}/roadmap/me")
	public StudentRoadmapResponse mine(@PathVariable UUID cohortId) {
		return StudentRoadmapResponse.of(progress.mine(CurrentUser.require(), cohortId));
	}

	/**
	 * Lo puede pedir quien tiene {@code roadmap.progress.read} con papel en la cohorte o {@code roadmap.progress.read-all}:
	 * dos permisos que no se incluyen, así que lo decide {@code RoadmapAccess} y no la anotación.
	 */
	@Authenticated
	@GetMapping("/cohorts/{cohortId}/roadmap/students/{studentId}")
	public StudentRoadmapResponse ofStudent(@PathVariable UUID cohortId, @PathVariable UUID studentId) {
		return StudentRoadmapResponse.of(progress.ofStudent(CurrentUser.require(), cohortId, studentId));
	}
}
