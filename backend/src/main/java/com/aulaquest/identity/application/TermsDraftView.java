package com.aulaquest.identity.application;

import java.util.UUID;

import com.aulaquest.identity.domain.TermsDraft;

public record TermsDraftView(UUID id, int revision, String content, String summary) {

	static TermsDraftView of(TermsDraft draft) {
		return new TermsDraftView(draft.id(), draft.revision(), draft.content(), draft.summary());
	}
}
