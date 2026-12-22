package com.aulaquest.roadmap.domain.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Los topes de una regla, en sus bordes (criterio 4). */
class RuleLimitsTest {

	@Test
	void profundidad_5_pasa_y_6_no() {
		assertThat(RuleLimits.check(nested(5))).isNotNull();
		assertInvalid(nested(6));
	}

	@Test
	void veinte_operandos_pasan_y_veintiuno_no() {
		assertThat(RuleLimits.check(group(Rule.Op.OR, null, leaves(20)))).isNotNull();
		assertInvalid(group(Rule.Op.OR, null, leaves(21)));
	}

	@Test
	void cincuenta_hojas_pasan_y_cincuenta_y_una_no() {
		// Tres grupos de 20, 20 y 10 hojas: ningún grupo pasa de 20 operandos.
		assertThat(RuleLimits.check(group(Rule.Op.AND, null, List.of(group(Rule.Op.OR, null, leaves(20)),
				group(Rule.Op.OR, null, leaves(20)), group(Rule.Op.OR, null, leaves(10)))))).isNotNull();
		assertInvalid(group(Rule.Op.AND, null, List.of(group(Rule.Op.OR, null, leaves(20)),
				group(Rule.Op.OR, null, leaves(20)), group(Rule.Op.OR, null, leaves(11)))));
	}

	@Test
	void la_xp_minima_va_de_1_a_10_millones() {
		assertThat(RuleLimits.check(group(Rule.Op.AND, 1L, List.of()))).isNotNull();
		assertThat(RuleLimits.check(group(Rule.Op.AND, 10_000_000L, List.of()))).isNotNull();
		assertInvalid(group(Rule.Op.AND, 0L, List.of()));
		assertInvalid(group(Rule.Op.AND, 10_000_001L, List.of()));
		assertInvalid(group(Rule.Op.AND, -5L, leaves(1)));
		// También en un grupo anidado.
		assertInvalid(group(Rule.Op.AND, null, List.of(group(Rule.Op.OR, 10_000_001L, leaves(1)))));
	}

	@Test
	void un_grupo_vacio_sin_xp_minima_no_pide_nada_y_es_400() {
		assertInvalid(group(Rule.Op.AND, null, List.of()));
		assertInvalid(group(Rule.Op.AND, null, List.of(group(Rule.Op.OR, null, List.of()))));
	}

	@Test
	void una_hoja_repetida_en_el_mismo_grupo_es_400_y_en_grupos_distintos_no() {
		UUID id = UUID.randomUUID();
		assertInvalid(group(Rule.Op.OR, null, List.of(new Rule.NodeLeaf(id), new Rule.NodeLeaf(id))));
		assertInvalid(group(Rule.Op.OR, null, List.of(new Rule.SectionLeaf(id), new Rule.SectionLeaf(id))));
		assertThat(RuleLimits.check(group(Rule.Op.OR, null, List.of(new Rule.NodeLeaf(id),
				group(Rule.Op.AND, null, List.of(new Rule.NodeLeaf(id))))))).isNotNull();
		// Un nodo y una sección con el mismo id no son la misma hoja.
		assertThat(RuleLimits.check(group(Rule.Op.OR, null, List.of(new Rule.NodeLeaf(id), new Rule.SectionLeaf(id)))))
				.isNotNull();
	}

	@Test
	void el_parser_aplica_los_topes() {
		StringBuilder json = new StringBuilder("{\"op\": \"OR\", \"minXp\": 10000001, \"operands\": []}");
		assertThatThrownBy(() -> RuleParser.parse(tools.jackson.databind.json.JsonMapper.builder().build()
				.readTree(json.toString()))).isInstanceOf(ProblemException.class);
	}

	/** {@code levels} grupos uno dentro del otro, con una hoja en el último. */
	private static Rule.Group nested(int levels) {
		Rule.Group current = group(Rule.Op.AND, null, leaves(1));
		for (int i = 1; i < levels; i++) {
			current = group(Rule.Op.AND, null, List.of(current));
		}
		return current;
	}

	private static List<Rule> leaves(int count) {
		List<Rule> leaves = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			leaves.add(new Rule.NodeLeaf(UUID.randomUUID()));
		}
		return leaves;
	}

	private static Rule.Group group(Rule.Op op, Long minXp, List<Rule> operands) {
		return new Rule.Group(op, minXp, operands);
	}

	private static void assertInvalid(Rule.Group rule) {
		assertThatThrownBy(() -> RuleLimits.check(rule)).isInstanceOfSatisfying(ProblemException.class,
				problem -> assertThat(problem.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
	}
}
