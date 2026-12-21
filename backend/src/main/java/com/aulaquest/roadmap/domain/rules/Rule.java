package com.aulaquest.roadmap.domain.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Una regla de desbloqueo ya leída por {@link RuleParser}: un grupo {@code AND} u {@code OR}, con XP mínima opcional,
 * cuyos operandos son otros grupos u hojas ("aprobó el nodo X", "completó la sección Y"). La raíz de una regla
 * siempre es un grupo. Como el viejo ({@code services/roadmap/src/main/java/com/utn/tpi/roadmap/entities/UnlockRuleGroupEntity.java:41-55}),
 * pero en un solo {@code jsonb} y no en dos tablas.
 */
public sealed interface Rule permits Rule.Group, Rule.NodeLeaf, Rule.SectionLeaf {

	/** {@code AND} pide todos los operandos; {@code OR}, al menos uno. */
	enum Op {
		AND,
		OR
	}

	/**
	 * Un grupo. {@code minXp} es {@code null} si no pide XP. Un grupo sin operandos solo pide su XP (lo revisa
	 * {@link RuleLimits}: sin XP no se guarda).
	 */
	record Group(Op op, Long minXp, List<Rule> operands) implements Rule {
		public Group {
			Objects.requireNonNull(op);
			operands = List.copyOf(operands);
		}

		/** Las hojas de la regla, de todos los niveles, en el orden en que aparecen. */
		public List<Rule> leaves() {
			List<Rule> leaves = new ArrayList<>();
			collect(this, leaves);
			return leaves;
		}

		/** Niveles de grupos: un grupo solo de hojas es 1. */
		public int depth() {
			int deepest = 0;
			for (Rule operand : operands) {
				if (operand instanceof Group group) {
					deepest = Math.max(deepest, group.depth());
				}
			}
			return deepest + 1;
		}

		private static void collect(Group group, List<Rule> leaves) {
			for (Rule operand : group.operands) {
				if (operand instanceof Group inner) {
					collect(inner, leaves);
				} else {
					leaves.add(operand);
				}
			}
		}
	}

	/** "Aprobó el nodo": se cumple con el desafío del nodo aprobado. */
	record NodeLeaf(UUID nodeId) implements Rule {
		public NodeLeaf {
			Objects.requireNonNull(nodeId);
		}
	}

	/** "Completó la sección": se cumple con la sección completa. */
	record SectionLeaf(UUID sectionId) implements Rule {
		public SectionLeaf {
			Objects.requireNonNull(sectionId);
		}
	}
}
