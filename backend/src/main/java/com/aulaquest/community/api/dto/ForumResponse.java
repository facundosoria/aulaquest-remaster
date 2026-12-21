package com.aulaquest.community.api.dto;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.community.application.ForumDetails;

/** Un foro. */
public record ForumResponse(UUID id, UUID cohortId, String title, String description, int displayOrder,
		boolean archived, Instant createdAt, Instant updatedAt) {

	public static ForumResponse of(ForumDetails forum) {
		return new ForumResponse(forum.id(), forum.cohortId(), forum.title(), forum.description(), forum.displayOrder(),
				forum.archived(), forum.createdAt(), forum.updatedAt());
	}
}
