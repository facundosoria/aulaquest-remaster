package com.aulaquest.community.application;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.community.domain.Forum;

/** Un foro. */
public record ForumDetails(UUID id, UUID cohortId, String title, String description, int displayOrder,
		boolean archived, Instant createdAt, Instant updatedAt) {

	static ForumDetails of(Forum forum) {
		return new ForumDetails(forum.id(), forum.cohortId(), forum.title(), forum.description(), forum.displayOrder(),
				forum.archived(), forum.createdAt(), forum.updatedAt());
	}
}
