package com.aulaquest.courses.application;

import java.util.UUID;

import com.aulaquest.courses.domain.CourseContent;

public record ContentView(UUID id, String kind, String title, String description, String url, int version) {

	static ContentView of(CourseContent content) {
		return new ContentView(content.id(), content.kind().name(), content.title(), content.description(),
				content.url(), content.version());
	}
}
