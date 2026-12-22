package com.aulaquest.roadmap.domain.rules;

import java.time.Instant;

import com.aulaquest.roadmap.domain.rules.NodeState.Inputs;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** La precedencia de los estados de un nodo y de una sección (criterios 9, 14 y 15). */
class NodeStateTest {

	private static final Instant NOW = Instant.parse("2026-12-21T12:00:00Z");
	private static final Instant PAST = NOW.minusSeconds(60);
	private static final Instant FUTURE = NOW.plusSeconds(60);

	@Test
	void aprobado_gana_sobre_todo() {
		assertThat(NodeState.of(new Inputs(false, true, false, PAST, FUTURE, false), NOW)).isEqualTo(NodeState.PASSED);
	}

	@Test
	void un_desafio_en_borrador_o_archivado_es_unavailable_antes_que_cerrado() {
		assertThat(NodeState.of(new Inputs(false, false, false, PAST, FUTURE, false), NOW)).isEqualTo(NodeState.UNAVAILABLE);
	}

	@Test
	void vencido_es_closed_antes_que_no_abierto_o_trabado_y_en_el_instante_del_vencimiento_ya_vencio() {
		assertThat(NodeState.of(new Inputs(false, false, true, PAST, FUTURE, false), NOW)).isEqualTo(NodeState.CLOSED);
		assertThat(NodeState.of(new Inputs(false, false, true, NOW, null, true), NOW)).isEqualTo(NodeState.CLOSED);
	}

	@Test
	void antes_de_la_apertura_es_not_yet_open_antes_que_locked_y_en_el_instante_ya_abrio() {
		assertThat(NodeState.of(new Inputs(false, false, true, null, FUTURE, false), NOW)).isEqualTo(NodeState.NOT_YET_OPEN);
		assertThat(NodeState.of(new Inputs(false, false, true, null, NOW, true), NOW)).isEqualTo(NodeState.AVAILABLE);
	}

	@Test
	void sin_la_regla_cumplida_es_locked_y_con_ella_available() {
		assertThat(NodeState.of(new Inputs(false, false, true, FUTURE, PAST, false), NOW)).isEqualTo(NodeState.LOCKED);
		assertThat(NodeState.of(new Inputs(false, false, true, FUTURE, PAST, true), NOW)).isEqualTo(NodeState.AVAILABLE);
	}

	@Test
	void un_contenido_solo_es_not_yet_open_locked_o_available() {
		assertThat(NodeState.of(new Inputs(true, false, false, null, FUTURE, false), NOW)).isEqualTo(NodeState.NOT_YET_OPEN);
		assertThat(NodeState.of(new Inputs(true, false, false, null, null, false), NOW)).isEqualTo(NodeState.LOCKED);
		assertThat(NodeState.of(new Inputs(true, false, false, null, null, true), NOW)).isEqualTo(NodeState.AVAILABLE);
	}

	@Test
	void la_apertura_que_cuenta_es_la_mas_tardia_de_la_seccion_y_del_nodo() {
		assertThat(NodeState.later(PAST, FUTURE)).isEqualTo(FUTURE);
		assertThat(NodeState.later(FUTURE, PAST)).isEqualTo(FUTURE);
		assertThat(NodeState.later(null, PAST)).isEqualTo(PAST);
		assertThat(NodeState.later(PAST, null)).isEqualTo(PAST);
		assertThat(NodeState.later(null, null)).isNull();
	}

	@Test
	void una_seccion_no_abierta_antes_que_trabada() {
		assertThat(NodeState.Section.of(FUTURE, false, NOW)).isEqualTo(NodeState.Section.NOT_YET_OPEN);
		assertThat(NodeState.Section.of(PAST, false, NOW)).isEqualTo(NodeState.Section.LOCKED);
		assertThat(NodeState.Section.of(NOW, true, NOW)).isEqualTo(NodeState.Section.OPEN);
		assertThat(NodeState.Section.of(null, true, NOW)).isEqualTo(NodeState.Section.OPEN);
	}
}
