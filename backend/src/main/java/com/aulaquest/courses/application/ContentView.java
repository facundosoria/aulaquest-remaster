package com.aulaquest.courses.application;

import java.util.UUID;

import com.aulaquest.courses.domain.CourseContent;

/** Un enlace trae {@code url}; un archivo, {@code fileName}, {@code mediaType} y {@code size}. */
public record ContentView(UUID id, String kind, String title, String description, String url, String fileName,
		String mediaType, Long size, int version) {

	static ContentView of(CourseContent content) {
		return new ContentView(content.id(), content.kind().name(), content.title(), content.description(),
				content.url(), content.fileName(), content.mediaType(), content.sizeBytes(), content.version());
	}
}
