package com.aulaquest.roadmap.domain.rules;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.aulaquest.roadmap.domain.rules.RuleEvaluator.Facts;
import com.aulaquest.roadmap.domain.rules.RuleEvaluator.Missing;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** La parte pura de los criterios 10 a 13 y 17: AND, OR, XP mínima, lo que falta y los desafíos archivados. */
class RuleEvaluatorTest {

	private final UUID a = UUID.randomUUID();
	private final UUID b = UUID.randomUUID();
	private final UUID s1 = UUID.randomUUID();

	@Test
	void sin_regla_se_cumple() {
		assertThat(RuleEvaluator.missing(null, facts(Set.of(), 0))).isEqualTo(Missing.NOTHING);
	}

	@Test
	void and_pide_todos_y_dice_cuales_faltan() {
		Rule.Group rule = group(Rule.Op.AND, null, node(a), node(b), section(s1));

		Missing missing = RuleEvaluator.missing(rule, facts(Set.of(a), 0));

		assertThat(missing.nodes()).containsExactly(b);
		assertThat(missing.sections()).containsExactly(s1);
		assertThat(missing.xp()).isZero();
		assertThat(RuleEvaluator.isMet(rule, new Facts(Set.of(a, b), Set.of(), Set.of(s1), 0))).isTrue();
	}

	@Test
	void or_se_cumple_con_uno_solo() {
		Rule.Group rule = group(Rule.Op.OR, null, node(a), node(b));

		assertThat(RuleEvaluator.isMet(rule, facts(Set.of(a), 0))).isTrue();
		assertThat(RuleEvaluator.isMet(rule, facts(Set.of(b), 0))).isTrue();
		assertThat(RuleEvaluator.missing(rule, facts(Set.of(), 0)).nodes()).containsExactly(a, b);
	}

	@Test
	void la_xp_minima_se_suma_a_los_operandos_y_dice_cuanta_falta() {
		Rule.Group rule = group(Rule.Op.AND, 200L);

		assertThat(RuleEvaluator.missing(rule, facts(Set.of(), 199))).isEqualTo(new Missing(List.of(), List.of(), 1));
		assertThat(RuleEvaluator.isMet(rule, facts(Set.of(), 200))).isTrue();

		Rule.Group withOperand = group(Rule.Op.OR, 200L, node(a));
		Missing both = RuleEvaluator.missing(withOperand, facts(Set.of(), 150));
		assertThat(both.nodes()).containsExactly(a);
		assertThat(both.xp()).isEqualTo(50);
		assertThat(RuleEvaluator.missing(withOperand, facts(Set.of(a), 150))).isEqualTo(new Missing(List.of(), List.of(), 50));
	}

	@Test
	void un_grupo_anidado_que_no_se_cumple_suma_lo_suyo_y_uno_que_no_hace_falta_no() {
		Rule.Group rule = group(Rule.Op.AND, null, node(a), group(Rule.Op.OR, 300L, node(b)));

		Missing missing = RuleEvaluator.missing(rule, facts(Set.of(), 100));

		assertThat(missing.nodes()).containsExactly(a, b);
		assertThat(missing.xp()).isEqualTo(200);

		Rule.Group alternative = group(Rule.Op.OR, null, node(a), group(Rule.Op.AND, 300L, node(b)));
		assertThat(RuleEvaluator.isMet(alternative, facts(Set.of(a), 0))).isTrue();
	}

	@Test
	void una_hoja_a_un_nodo_con_el_desafio_archivado_se_da_por_cumplida() {
		Rule.Group rule = group(Rule.Op.AND, null, node(a));

		assertThat(RuleEvaluator.isMet(rule, new Facts(Set.of(), Set.of(a), Set.of(), 0))).isTrue();
		assertThat(RuleEvaluator.isMet(rule, new Facts(Set.of(), Set.of(b), Set.of(), 0))).isFalse();
	}

	private static Facts facts(Set<UUID> passed, long xp) {
		return new Facts(passed, Set.of(), Set.of(), xp);
	}

	private static Rule.Group group(Rule.Op op, Long minXp, Rule... operands) {
		return new Rule.Group(op, minXp, List.of(operands));
	}

	private static Rule node(UUID id) {
		return new Rule.NodeLeaf(id);
	}

	private static Rule section(UUID id) {
		return new Rule.SectionLeaf(id);
	}
}
