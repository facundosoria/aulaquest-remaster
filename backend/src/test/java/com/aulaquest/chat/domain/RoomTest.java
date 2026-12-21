package com.aulaquest.chat.domain;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.chat.domain.rules.PairKey;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Lo que una sala sabe hacer sola: nacer, numerar sus mensajes sin saltos y decir de qué es. */
class RoomTest {

	private static final Instant NOW = Instant.parse("2026-12-21T12:00:00Z");

	@Test
	void la_sala_de_una_cohorte_nace_sin_mensajes() {
		UUID cohorte = UUID.randomUUID();

		Room sala = Room.forCohort(cohorte, NOW);

		assertThat(sala.kind()).isEqualTo(RoomKind.COHORT);
		assertThat(sala.isCohort()).isTrue();
		assertThat(sala.isDirect()).isFalse();
		assertThat(sala.cohortId()).isEqualTo(cohorte);
		assertThat(sala.lastSeq()).isZero();
		assertThat(sala.lastMessageAt()).isNull();
		assertThat(sala.createdAt()).isEqualTo(NOW);
	}

	@Test
	void el_directo_guarda_el_par_ordenado() {
		UUID uno = UUID.randomUUID();
		UUID otro = UUID.randomUUID();

		Room sala = Room.direct(PairKey.of(otro, uno), NOW);

		assertThat(sala.kind()).isEqualTo(RoomKind.DIRECT);
		assertThat(sala.isDirect()).isTrue();
		assertThat(sala.cohortId()).isNull();
		assertThat(sala.pair()).isEqualTo(PairKey.of(uno, otro));
	}

	@Test
	void la_sala_de_una_cohorte_no_tiene_par() {
		assertThatThrownBy(() -> Room.forCohort(UUID.randomUUID(), NOW).pair()).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void el_numero_siguiente_no_salta_ninguno() {
		Room sala = Room.forCohort(UUID.randomUUID(), NOW);

		assertThat(sala.nextSeq(NOW.plusSeconds(1))).isEqualTo(1);
		assertThat(sala.nextSeq(NOW.plusSeconds(2))).isEqualTo(2);
		assertThat(sala.nextSeq(NOW.plusSeconds(3))).isEqualTo(3);
		assertThat(sala.lastSeq()).isEqualTo(3);
	}

	@Test
	void deja_la_hora_del_ultimo_mensaje_y_esa_hora_no_retrocede() {
		Room sala = Room.forCohort(UUID.randomUUID(), NOW);

		sala.nextSeq(NOW.plusSeconds(5));
		sala.nextSeq(NOW.plusSeconds(3));

		assertThat(sala.lastMessageAt()).isEqualTo(NOW.plusSeconds(5));
	}

	@Test
	void sin_cohorte_o_sin_par_no_se_arma() {
		assertThatThrownBy(() -> Room.forCohort(null, NOW)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> Room.direct(null, NOW)).isInstanceOf(NullPointerException.class);
	}
}
