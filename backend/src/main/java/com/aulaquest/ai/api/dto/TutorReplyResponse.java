package com.aulaquest.ai.api.dto;

import com.aulaquest.ai.application.TutorService;

public record TutorReplyResponse(TutorMessageResponse studentMessage, TutorMessageResponse reply, boolean truncated,
		int remainingToday, int remainingInChallenge) {

	public static TutorReplyResponse of(TutorService.Exchange exchange) {
		return new TutorReplyResponse(TutorMessageResponse.of(exchange.studentMessage()),
				TutorMessageResponse.of(exchange.reply()), exchange.truncated(), exchange.remainingToday(),
				exchange.remainingInChallenge());
	}
}
