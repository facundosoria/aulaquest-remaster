package com.aulaquest.roadmap.application;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.aulaquest.challenges.spi.ChallengeDirectory;
import com.aulaquest.challenges.spi.ChallengeResults;
import com.aulaquest.challenges.spi.ChallengeSummary;
import com.aulaquest.challenges.spi.StudentChallengeResult;
import com.aulaquest.economy.spi.AccountView;
import com.aulaquest.economy.spi.EconomyAccounts;
import com.aulaquest.roadmap.domain.Node;
import com.aulaquest.roadmap.domain.Section;
import com.aulaquest.roadmap.domain.port.Nodes;
import com.aulaquest.roadmap.domain.port.Roadmaps;
import com.aulaquest.roadmap.domain.port.Sections;
import org.springframework.stereotype.Component;

/**
 * Lo que hace falta para evaluar el camino de un alumno, leído en la transacción de quien pide y sin bloquear: el camino
 * (dos consultas, secciones y nodos), los desafíos de la cohorte y los resultados del alumno ({@code challenges.spi},
 * de la base) y, solo si el camino tiene nodos de recuperación, sus vidas ({@code economy.spi.EconomyAccounts}, sin
 * bloquear la cuenta: {@code plan.md}, "Riesgos"). {@code roadmap} no copia nada de esto.
 */
@Component
class ProgressReader {

	private final Roadmaps roadmaps;
	private final Sections sections;
	private final Nodes nodes;
	private final ChallengeDirectory directory;
	private final ChallengeResults results;
	private final EconomyAccounts accounts;

	ProgressReader(Roadmaps roadmaps, Sections sections, Nodes nodes, ChallengeDirectory directory,
			ChallengeResults results, EconomyAccounts accounts) {
		this.roadmaps = roadmaps;
		this.sections = sections;
		this.nodes = nodes;
		this.directory = directory;
		this.results = results;
		this.accounts = accounts;
	}

	/**
	 * Lo leído: el camino (vacío si la cohorte no tiene), los desafíos de la cohorte, los resultados del alumno y sus
	 * vidas contando las que están en juego ({@code null} si el camino no tiene nodos de recuperación o el alumno no
	 * tiene cuenta).
	 */
	record Snapshot(List<Section> sections, List<Node> nodes, Map<UUID, ChallengeSummary> challenges,
			List<StudentChallengeResult> results, Integer lives) {

		/** La XP de sus intentos en la cohorte, en el camino o no: la que cuenta para las reglas. */
		long challengeXp() {
			return results.stream().mapToLong(StudentChallengeResult::xpAwarded).sum();
		}

		ProgressEvaluator.Inputs inputs() {
			return ProgressEvaluator.Inputs.of(sections, nodes, challenges, ProgressEvaluator.passed(results),
					challengeXp(), lives);
		}
	}

	/** El camino de la cohorte para el alumno. */
	Snapshot read(UUID cohortId, UUID studentId) {
		return roadmaps.findByCohortId(cohortId).map(roadmap -> readRoadmap(roadmap.id(), cohortId, studentId))
				.orElseGet(() -> new Snapshot(List.of(), List.of(), Map.of(), results.ofStudent(cohortId, studentId),
						null));
	}

	/** Lo mismo, cuando ya se sabe el camino. */
	Snapshot readRoadmap(UUID roadmapId, UUID cohortId, UUID studentId) {
		List<Node> roadmapNodes = nodes.findByRoadmapIdOrderByPositionAscIdAsc(roadmapId);
		Integer lives = roadmapNodes.stream().anyMatch(Node::isRecovery)
				? accounts.find(cohortId, studentId).map(AccountView::lives).orElse(null)
				: null;
		return new Snapshot(sections.findByRoadmapIdOrderByPositionAscIdAsc(roadmapId), roadmapNodes,
				directory.inCohort(cohortId).stream()
						.collect(Collectors.toMap(ChallengeSummary::id, Function.identity())),
				results.ofStudent(cohortId, studentId), lives);
	}
}
