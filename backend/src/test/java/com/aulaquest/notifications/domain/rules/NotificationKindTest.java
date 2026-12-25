package com.aulaquest.notifications.domain.rules;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** La lista de avisos de la campana: la que dice el plan, con su categoría y su pantalla. */
class NotificationKindTest {

	@Test
	void son_los_catorce_del_plan_y_sus_nombres_entran_en_la_columna() {
		assertThat(NotificationKind.values()).extracting(Enum::name).containsExactly("CHALLENGE_PUBLISHED",
				"ATTEMPT_GRADED", "ATTEMPT_CORRECTED", "COINS_GRANTED", "COINS_REMOVED", "COINS_GRANT_VOIDED", "COMMUNITY_ANSWER",
				"COMMUNITY_COMMENT", "COMMUNITY_ANSWER_ACCEPTED", "COMMUNITY_VALIDATED", "COMMUNITY_HIDDEN",
				"COMMUNITY_REPORT", "COMMUNITY_REPORT_RESOLVED", "TERMS_PUBLISHED");
		for (NotificationKind kind : NotificationKind.values()) {
			assertThat(kind.name().length()).isLessThanOrEqualTo(NotificationKind.MAX_NAME);
		}
	}

	@Test
	void cada_tipo_tiene_su_categoria_y_su_pantalla() {
		assertThat(NotificationKind.CHALLENGE_PUBLISHED.category()).isEqualTo(NotificationCategory.CHALLENGES);
		assertThat(NotificationKind.ATTEMPT_GRADED.category()).isEqualTo(NotificationCategory.CHALLENGES);
		assertThat(NotificationKind.COINS_GRANT_VOIDED.category()).isEqualTo(NotificationCategory.COINS);
		assertThat(NotificationKind.COMMUNITY_REPORT.category()).isEqualTo(NotificationCategory.COMMUNITY);
		assertThat(NotificationKind.CHALLENGE_PUBLISHED.link()).isEqualTo(LinkTarget.CHALLENGE);
		assertThat(NotificationKind.ATTEMPT_GRADED.link()).isEqualTo(LinkTarget.ATTEMPT);
		assertThat(NotificationKind.COINS_REMOVED.link()).isEqualTo(LinkTarget.COINS_ACCOUNT);
		assertThat(NotificationKind.COMMUNITY_REPORT.link()).isEqualTo(LinkTarget.REPORTS);
		assertThat(NotificationKind.COMMUNITY_REPORT_RESOLVED.link()).isEqualTo(LinkTarget.POST);
	}
}
