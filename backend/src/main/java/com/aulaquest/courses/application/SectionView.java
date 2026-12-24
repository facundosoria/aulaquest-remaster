package com.aulaquest.courses.application;

import java.util.UUID;

import com.aulaquest.courses.domain.CourseSection;

public record SectionView(UUID id, String title, String description, boolean visible, int version) {

	static SectionView of(CourseSection section) {
		return new SectionView(section.id(), section.title(), section.description(), section.isVisible(),
				section.version());
	}
}
