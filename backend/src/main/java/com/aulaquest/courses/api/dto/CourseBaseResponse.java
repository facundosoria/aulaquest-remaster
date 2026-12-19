package com.aulaquest.courses.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.courses.application.CourseBaseView;

public record CourseBaseResponse(UUID id, String name, String shortName, String shortDescription,
		String longDescription, boolean active, Instant createdAt, Instant updatedAt) {

	public static CourseBaseResponse of(CourseBaseView view) {
		return new CourseBaseResponse(view.id(), view.name(), view.shortName(), view.shortDescription(),
				view.longDescription(), view.active(), view.createdAt(), view.updatedAt());
	}
}
