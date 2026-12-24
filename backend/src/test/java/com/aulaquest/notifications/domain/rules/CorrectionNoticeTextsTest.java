package com.aulaquest.notifications.domain.rules;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** El aviso de una nota que cambió entra en su columna con el título de desafío más largo (100). */
class CorrectionNoticeTextsTest {

	@Test
	void entra_en_la_columna_con_el_titulo_mas_largo() {
		for (boolean annulled : new boolean[] { true, false }) {
			NotificationTexts.Text text = NotificationTexts.attemptCorrected(annulled, "x".repeat(100));

			assertThat(text.title().length()).isLessThanOrEqualTo(NotificationTexts.MAX_TITLE);
			assertThat(text.body().length()).isLessThanOrEqualTo(NotificationTexts.MAX_BODY);
		}
	}
}
