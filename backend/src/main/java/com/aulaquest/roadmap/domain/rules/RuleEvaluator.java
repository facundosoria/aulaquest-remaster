package com.aulaquest.roadmap.domain.rules;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Decide si un alumno cumple una regla y, si no, qué le falta. Copia las reglas del viejo
 * ({@code services/roadmap/src/main/java/com/utn/tpi/roadmap/rules/RuleEvaluator.java:59-81}):
 *
 * <ul>
 *   <li>{@code AND} pide todos los operandos; {@code OR}, al menos uno; un grupo sin operandos solo pide su XP;</li>
 *   <li>la XP mínima es una condición más del mismo grupo: se cumple si se cumplen los operandos <b>y</b> la XP;</li>
 *   <li>una hoja de nodo se cumple con el nodo aprobado; una de sección, con la sección completa.</li>
 * </ul>
 *
 * <p><i>Cambia</i> ({@code plan.md}, "Decisiones"): una hoja a un nodo cuyo desafío se archivó sin que el alumno lo
 * aprobara se da por cumplida, para que archivar un desafío no trabe a los alumnos para siempre. Lo más cercano en el
 * viejo era la poda de las hojas muertas al leer ({@code PrerequisiteService.java}, {@code aliveOnly}).
 *
 * <p>No lee nada: recibe los hechos del alumno ({@link Facts}). Nunca evalúa otra regla, así que un ciclo que se
 * colara no lo cuelga.
 */
public final class RuleEvaluator {

	private RuleEvaluator() {
	}

	/**
	 * Lo que se sabe del alumno, ya calculado.
	 *
	 * @param passedNodes los nodos cuyo desafío aprobó
	 * @param archivedNodes los nodos cuyo desafío está archivado (aprobados o no)
	 * @param completeSections las secciones que completó
	 * @param xp la XP que cuenta para las reglas: la de desafíos, sin la acreditada por otros módulos
	 */
	public record Facts(Set<UUID> passedNodes, Set<UUID> archivedNodes, Set<UUID> completeSections, long xp) {
		public Facts {
			passedNodes = Set.copyOf(passedNodes);
			archivedNodes = Set.copyOf(archivedNodes);
			completeSections = Set.copyOf(completeSections);
		}
	}

	/**
	 * Lo que falta: los nodos por aprobar y las secciones por completar de los grupos que no se cumplen, y la XP que
	 * falta para la XP mínima más alta de esos grupos. Vacío si la regla se cumple.
	 */
	public record Missing(List<UUID> nodes, List<UUID> sections, long xp) {
		public static final Missing NOTHING = new Missing(List.of(), List.of(), 0);

		public Missing {
			nodes = List.copyOf(nodes);
			sections = List.copyOf(sections);
		}

		public boolean isEmpty() {
			return nodes.isEmpty() && sections.isEmpty() && xp == 0;
		}
	}

	/** Sin regla, se cumple. */
	public static boolean isMet(Rule.Group rule, Facts facts) {
		return missing(rule, facts).isEmpty();
	}

	/** Lo que le falta para cumplir la regla; {@link Missing#NOTHING} si se cumple o no hay regla. */
	public static Missing missing(Rule.Group rule, Facts facts) {
		if (rule == null) {
			return Missing.NOTHING;
		}
		Gap gap = new Gap();
		if (evaluate(rule, facts, gap)) {
			return Missing.NOTHING;
		}
		return new Missing(List.copyOf(gap.nodes), List.copyOf(gap.sections), gap.xp);
	}

	/** Si el grupo se cumple; si no, suma a {@code gap} lo que le falta. */
	private static boolean evaluate(Rule.Group group, Facts facts, Gap gap) {
		Gap own = new Gap();
		int met = 0;
		for (Rule operand : group.operands()) {
			switch (operand) {
				case Rule.Group inner -> {
					if (evaluate(inner, facts, own)) {
						met++;
					}
				}
				case Rule.NodeLeaf leaf -> {
					if (nodeMet(leaf.nodeId(), facts)) {
						met++;
					} else {
						own.nodes.add(leaf.nodeId());
					}
				}
				case Rule.SectionLeaf leaf -> {
					if (facts.completeSections().contains(leaf.sectionId())) {
						met++;
					} else {
						own.sections.add(leaf.sectionId());
					}
				}
			}
		}
		boolean operandsMet = group.operands().isEmpty()
				|| (group.op() == Rule.Op.OR ? met > 0 : met == group.operands().size());
		long missingXp = group.minXp() == null ? 0 : Math.max(0, group.minXp() - facts.xp());
		if (operandsMet && missingXp == 0) {
			return true;
		}
		if (!operandsMet) {
			gap.nodes.addAll(own.nodes);
			gap.sections.addAll(own.sections);
			gap.xp = Math.max(gap.xp, own.xp);
		}
		gap.xp = Math.max(gap.xp, missingXp);
		return false;
	}

	private static boolean nodeMet(UUID nodeId, Facts facts) {
		return facts.passedNodes().contains(nodeId) || facts.archivedNodes().contains(nodeId);
	}

	private static final class Gap {
		private final Set<UUID> nodes = new LinkedHashSet<>();
		private final Set<UUID> sections = new LinkedHashSet<>();
		private long xp;
	}
}
