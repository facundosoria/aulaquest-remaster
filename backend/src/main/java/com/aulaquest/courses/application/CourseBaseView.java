package com.aulaquest.courses.application;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.courses.domain.CourseBase;

public record CourseBaseView(UUID id, String name, String shortName, String shortDescription,
		String longDescription, boolean active, Instant createdAt, Instant updatedAt) {

	static CourseBaseView of(CourseBase base) {
		return new CourseBaseView(base.id(), base.name(), base.shortName(), base.shortDescription(),
				base.longDescription(), base.isActive(), base.createdAt(), base.updatedAt());
	}
}
