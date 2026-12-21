package com.aulaquest.roadmap.application;

import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.aulaquest.challenges.spi.ChallengeResultStatus;
import com.aulaquest.challenges.spi.ChallengeStatus;
import com.aulaquest.challenges.spi.ChallengeSummary;
import com.aulaquest.challenges.spi.StudentChallengeResult;
import com.aulaquest.roadmap.domain.LivesPolicy;
import com.aulaquest.roadmap.domain.Node;
import com.aulaquest.roadmap.domain.Section;
import com.aulaquest.roadmap.domain.rules.NodeState;
import com.aulaquest.roadmap.domain.rules.Rule;
import com.aulaquest.roadmap.domain.rules.RuleEvaluator;

/**
 * El único punto que evalúa el camino de un alumno ({@code plan.md}, "Enfoque"): lo usan la vista del alumno, la del
 * personal y la apertura de un desafío. No lee nada: recibe el camino, lo que dice {@code challenges} de los desafíos y
 * de los resultados del alumno, su XP de desafíos, sus vidas (si el camino tiene nodos de recuperación) y la hora.
 *
 * <ul>
 *   <li><b>Aprobado</b>: el resultado del alumno en el desafío está {@code PASSED}.</li>
 *   <li><b>Sección completa</b>: aprobó todos sus nodos de desafío obligatorio que no son de recuperación; un desafío
 *       archivado sin aprobar no cuenta; sin ninguno, está completa ({@code SectionPrerequisiteService.java:150-156},
 *       {@code CompletionCountability.java:18-20} del viejo; obligatorio lo dice el desafío).</li>
 *   <li><b>Reglas</b>: con {@link RuleEvaluator} y la XP de desafíos, nunca la acreditada
 *       ({@code RuleXpService.java:42-61} del viejo).</li>
 *   <li><b>Un nodo se abre</b> si pasó la apertura de su sección y la suya y se cumplen la regla de su sección y la
 *       suya ({@code GateEvaluator.java:276-279} del viejo, sin la ventana: el cierre es del desafío). Lo que falta es
 *       lo de las dos reglas juntas.</li>
 *   <li><b>Un nodo de recuperación</b>, además, solo con cero vidas, contando las que están en juego
 *       ({@code GateEvaluator.java:276-279} del viejo); si no, {@code LIVES_AVAILABLE}. Sin cuenta en {@code economy}
 *       cuenta como que tiene: la cuenta se crea con las vidas iniciales. Aprobarlo no lo deja aprobado, porque se
 *       vuelve a hacer cada vez que se queda sin vidas (spec, "Recuperación"): su estado nunca es {@code PASSED}.</li>
 * </ul>
 */
final class ProgressEvaluator {

	/** El motivo de lo que falta cuando no se cumple una regla, como el {@code RuleGap} del viejo. */
	static final String RULE_NOT_MET = "RULE_NOT_MET";
	/** El motivo cuando la apertura no llegó. */
	static final String NOT_YET_OPEN = "NOT_YET_OPEN";
	/** El motivo de un nodo de recuperación cuando al alumno le quedan vidas. */
	static final String LIVES_AVAILABLE = "LIVES_AVAILABLE";

	private ProgressEvaluator() {
	}

	/**
	 * Lo que se evalúa.
	 *
	 * @param challenges lo que dice {@code challenges} de los desafíos de la cohorte, por id
	 * @param passedChallenges los desafíos que el alumno aprobó
	 * @param challengeXp la XP de sus intentos en la cohorte: la que cuenta para las reglas
	 * @param lives sus vidas, también las que están en juego; {@code null} si no tiene cuenta o no se leyeron
	 */
	record Inputs(List<SectionShape> sections, List<NodeShape> nodes, Map<UUID, ChallengeSummary> challenges,
			Set<UUID> passedChallenges, long challengeXp, Integer lives) {

		Inputs {
			sections = List.copyOf(sections);
			nodes = List.copyOf(nodes);
			challenges = Map.copyOf(challenges);
			passedChallenges = Set.copyOf(passedChallenges);
		}

		/** Sin las vidas: un nodo de recuperación queda cerrado con {@code LIVES_AVAILABLE}. */
		Inputs(List<SectionShape> sections, List<NodeShape> nodes, Map<UUID, ChallengeSummary> challenges,
				Set<UUID> passedChallenges, long challengeXp) {
			this(sections, nodes, challenges, passedChallenges, challengeXp, null);
		}

		static Inputs of(List<Section> sections, List<Node> nodes, Map<UUID, ChallengeSummary> challenges,
				Set<UUID> passedChallenges, long challengeXp, Integer lives) {
			return new Inputs(sections.stream().map(SectionShape::of).toList(), nodes.stream().map(NodeShape::of).toList(),
					challenges, passedChallenges, challengeXp, lives);
		}
	}

	/** Lo que el evaluador necesita de una sección. */
	record SectionShape(UUID id, Instant availableFrom, Rule.Group rule) {

		static SectionShape of(Section section) {
			return new SectionShape(section.id(), section.availableFrom(), section.rule());
		}
	}

	/** Lo que el evaluador necesita de un nodo; {@code challengeId} es {@code null} en uno de contenido. */
	record NodeShape(UUID id, UUID sectionId, UUID challengeId, LivesPolicy livesPolicy, Instant availableFrom,
			Rule.Group rule) {

		static NodeShape of(Node node) {
			return new NodeShape(node.id(), node.sectionId(), node.challengeId(), node.livesPolicy(),
					node.availableFrom(), node.rule());
		}
	}

	/** Lo que le falta a un alumno: los nodos por aprobar, las secciones por completar y la XP, con el motivo. */
	record Gap(List<UUID> nodes, List<UUID> sections, long xp, String reason) {

		Gap {
			nodes = List.copyOf(nodes);
			sections = List.copyOf(sections);
		}

		static Gap rule(RuleEvaluator.Missing missing) {
			return new Gap(missing.nodes(), missing.sections(), missing.xp(), RULE_NOT_MET);
		}

		/** Lo que falta de dos reglas juntas: los nodos y secciones de las dos, y la XP más alta. */
		static Gap rules(RuleEvaluator.Missing first, RuleEvaluator.Missing second) {
			Set<UUID> nodes = new LinkedHashSet<>(first.nodes());
			nodes.addAll(second.nodes());
			Set<UUID> sections = new LinkedHashSet<>(first.sections());
			sections.addAll(second.sections());
			return new Gap(List.copyOf(nodes), List.copyOf(sections), Math.max(first.xp(), second.xp()), RULE_NOT_MET);
		}
	}

	/** @param missing lo que falta si está {@code LOCKED}; si no, {@code null} */
	record SectionProgress(NodeState.Section state, boolean complete, Gap missing) {
	}

	/**
	 * @param denial lo que dice el camino al abrir un intento: {@code null} si lo deja, o el motivo
	 *     ({@code NOT_YET_OPEN}, {@code RULE_NOT_MET} o {@code LIVES_AVAILABLE}, el primero que corresponda)
	 * @param recovery si es un nodo de recuperación: el intento que deja abrir es de recuperación
	 * @param missing lo que falta si está {@code LOCKED}; si no, {@code null}
	 */
	record NodeProgress(NodeState state, String denial, boolean recovery, Gap missing) {
	}

	/** El camino evaluado, por id de sección y de nodo. */
	record Progress(Map<UUID, SectionProgress> sections, Map<UUID, NodeProgress> nodes) {

		Progress {
			sections = Map.copyOf(sections);
			nodes = Map.copyOf(nodes);
		}
	}

	static Progress evaluate(Inputs in, Instant now) {
		Set<UUID> passedNodes = new HashSet<>();
		Set<UUID> archivedNodes = new HashSet<>();
		Map<UUID, Boolean> complete = new HashMap<>();
		in.sections().forEach(section -> complete.put(section.id(), true));
		for (NodeShape node : in.nodes()) {
			if (node.challengeId() == null) {
				continue;
			}
			ChallengeSummary challenge = in.challenges().get(node.challengeId());
			boolean passed = in.passedChallenges().contains(node.challengeId());
			// Un desafío que challenges ya no conoce cuenta como archivado: no traba a nadie.
			boolean archived = challenge == null || challenge.status() == ChallengeStatus.ARCHIVED;
			if (passed) {
				passedNodes.add(node.id());
			}
			if (archived) {
				archivedNodes.add(node.id());
			}
			if (!passed && !archived && challenge.mandatory() && node.livesPolicy() != LivesPolicy.RECOVERY) {
				complete.put(node.sectionId(), false);
			}
		}
		Set<UUID> completeSections = new HashSet<>();
		complete.forEach((id, done) -> {
			if (done) {
				completeSections.add(id);
			}
		});
		RuleEvaluator.Facts facts = new RuleEvaluator.Facts(passedNodes, archivedNodes, completeSections,
				in.challengeXp());

		Map<UUID, SectionShape> sectionsById = new HashMap<>();
		Map<UUID, RuleEvaluator.Missing> sectionMissing = new HashMap<>();
		Map<UUID, SectionProgress> sections = new HashMap<>();
		for (SectionShape section : in.sections()) {
			RuleEvaluator.Missing missing = RuleEvaluator.missing(section.rule(), facts);
			NodeState.Section state = NodeState.Section.of(section.availableFrom(), missing.isEmpty(), now);
			sectionsById.put(section.id(), section);
			sectionMissing.put(section.id(), missing);
			sections.put(section.id(), new SectionProgress(state, completeSections.contains(section.id()),
					state == NodeState.Section.LOCKED ? Gap.rule(missing) : null));
		}

		Map<UUID, NodeProgress> nodes = new HashMap<>();
		for (NodeShape node : in.nodes()) {
			SectionShape section = sectionsById.get(node.sectionId());
			RuleEvaluator.Missing ofSection = sectionMissing.getOrDefault(node.sectionId(), RuleEvaluator.Missing.NOTHING);
			RuleEvaluator.Missing ofNode = RuleEvaluator.missing(node.rule(), facts);
			boolean rulesMet = ofSection.isEmpty() && ofNode.isEmpty();
			boolean recovery = node.livesPolicy() == LivesPolicy.RECOVERY;
			boolean livesLeft = recovery && (in.lives() == null || in.lives() > 0);
			Instant opensAt = NodeState.later(section == null ? null : section.availableFrom(), node.availableFrom());
			boolean opened = !NodeState.notYetOpen(opensAt, now);
			ChallengeSummary challenge = node.challengeId() == null ? null : in.challenges().get(node.challengeId());
			NodeState state = NodeState.of(new NodeState.Inputs(node.challengeId() == null,
					!recovery && passedNodes.contains(node.id()),
					challenge != null && challenge.status() == ChallengeStatus.PUBLISHED,
					challenge == null ? null : challenge.dueAt(), opensAt, rulesMet && !livesLeft), now);
			String denial = !opened ? NOT_YET_OPEN : !rulesMet ? RULE_NOT_MET : livesLeft ? LIVES_AVAILABLE : null;
			Gap missing = state != NodeState.LOCKED ? null
					: !rulesMet ? Gap.rules(ofSection, ofNode) : new Gap(List.of(), List.of(), 0, LIVES_AVAILABLE);
			nodes.put(node.id(), new NodeProgress(state, denial, recovery, missing));
		}
		return new Progress(sections, nodes);
	}

	/** Los desafíos aprobados, de lo que dice {@code challenges}. */
	static Set<UUID> passed(List<StudentChallengeResult> results) {
		return results.stream().filter(result -> result.status() == ChallengeResultStatus.PASSED)
				.map(StudentChallengeResult::challengeId).collect(Collectors.toUnmodifiableSet());
	}
}
