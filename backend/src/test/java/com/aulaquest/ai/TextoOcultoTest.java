package com.aulaquest.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.ai.api.dto.TutorMessageRequest;
import com.aulaquest.ai.api.dto.TutorMessageResponse;
import com.aulaquest.ai.api.dto.TutorReplyResponse;
import com.aulaquest.ai.application.TutorService;
import org.junit.jupiter.api.Test;

/** Ningún record que lleve texto de la conversación lo muestra en {@code toString}. */
class TextoOcultoTest {

	@Test
	void los_records_del_tutor_no_muestran_el_texto() {
		var line = new TutorService.Line(UUID.randomUUID(), "STUDENT", "secreto", Instant.EPOCH);
		var exchange = new TutorService.Exchange(line, line, false, 1, 1);

		for (Object record : List.of(line, exchange, new TutorMessageRequest("secreto"),
				TutorMessageResponse.of(line), TutorReplyResponse.of(exchange))) {
			assertThat(record.toString()).doesNotContain("secreto");
		}
	}
}
