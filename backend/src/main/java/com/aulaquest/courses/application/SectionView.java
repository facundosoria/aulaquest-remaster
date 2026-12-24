package com.aulaquest.courses.application;

import java.util.List;
import java.util.UUID;

import com.aulaquest.courses.domain.CourseSection;

public record SectionView(UUID id, String title, String description, boolean visible, int version,
		List<ContentView> contents) {

	static SectionView of(CourseSection section, List<ContentView> contents) {
		return new SectionView(section.id(), section.title(), section.description(), section.isVisible(),
				section.version(), contents);
	}
}
