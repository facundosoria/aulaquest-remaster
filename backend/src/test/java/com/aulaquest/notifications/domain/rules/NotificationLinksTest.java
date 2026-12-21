package com.aulaquest.notifications.domain.rules;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La parte pura del criterio 15: el enlace sale de ids y de una lista cerrada, nunca de un texto. */
class NotificationLinksTest {

	private static final UUID COHORT = UUID.fromString("00000000-0000-0000-0000-0000000000c0");
	private static final UUID SUBJECT = UUID.fromString("00000000-0000-0000-0000-0000000000d1");

	@Test
	void cada_destino_tiene_su_ruta() {
		assertThat(NotificationLinks.challenge(COHORT, SUBJECT))
				.isEqualTo("/courses/" + COHORT + "/challenges/" + SUBJECT);
		assertThat(NotificationLinks.attempt(SUBJECT)).isEqualTo("/attempts/" + SUBJECT + "/review");
		assertThat(NotificationLinks.coinsAccount(COHORT)).isEqualTo("/accounting/" + COHORT);
		assertThat(NotificationLinks.post(COHORT, SUBJECT)).isEqualTo("/courses/" + COHORT + "/community/posts/" + SUBJECT);
		assertThat(NotificationLinks.reports(COHORT)).isEqualTo("/courses/" + COHORT + "/community/moderation");
	}

	@Test
	void de_cada_destino_sale_la_misma_ruta_por_su_tipo() {
		for (LinkTarget target : LinkTarget.values()) {
			assertThat(NotificationLinks.of(target, COHORT, SUBJECT)).startsWith("/").doesNotContain("//")
					.doesNotContain("..").doesNotContain("?").doesNotContain("#");
		}
		assertThat(NotificationLinks.of(LinkTarget.POST, COHORT, SUBJECT)).isEqualTo(NotificationLinks.post(COHORT, SUBJECT));
		assertThat(NotificationLinks.of(LinkTarget.ATTEMPT, null, SUBJECT)).isEqualTo(NotificationLinks.attempt(SUBJECT));
		assertThat(NotificationLinks.of(LinkTarget.REPORTS, COHORT, null)).isEqualTo(NotificationLinks.reports(COHORT));
	}

	@Test
	void no_hay_forma_de_pasar_un_texto_ni_una_ruta_ajena() {
		// El tipo lo impide: ningún método público recibe algo que no sea un id o un destino de la lista.
		for (Method method : NotificationLinks.class.getDeclaredMethods()) {
			if (Modifier.isPublic(method.getModifiers())) {
				assertThat(Arrays.stream(method.getParameterTypes()))
						.as(method.getName()).allMatch(type -> type == UUID.class || type == LinkTarget.class);
			}
		}
	}

	@Test
	void el_enlace_mas_largo_entra_en_la_columna() {
		UUID id = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff");
		for (LinkTarget target : LinkTarget.values()) {
			assertThat(NotificationLinks.of(target, id, id).length()).isLessThanOrEqualTo(NotificationLinks.MAX_LENGTH);
		}
	}

	@Test
	void sin_el_id_que_pide_el_destino_es_un_error_de_programacion() {
		assertThatThrownBy(() -> NotificationLinks.of(LinkTarget.POST, COHORT, null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> NotificationLinks.of(LinkTarget.CHALLENGE, null, SUBJECT))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> NotificationLinks.of(LinkTarget.ATTEMPT, COHORT, null))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
