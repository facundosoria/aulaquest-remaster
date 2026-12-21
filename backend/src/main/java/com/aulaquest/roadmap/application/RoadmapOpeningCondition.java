package com.aulaquest.roadmap.application;

import java.util.Optional;

import com.aulaquest.challenges.spi.AttemptOpeningCondition;
import com.aulaquest.challenges.spi.OpeningDecision;
import com.aulaquest.challenges.spi.OpeningRequest;
import com.aulaquest.roadmap.domain.Node;
import com.aulaquest.roadmap.domain.port.Nodes;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lo que el camino dice al abrir un intento nuevo de un desafío ({@code challenges.spi.AttemptOpeningCondition}): un
 * desafío que no está en el camino se abre como siempre; uno que está, solo si pasó la apertura de su sección y la suya
 * ({@code NOT_YET_OPEN}) y se cumplen la regla de su sección y la suya ({@code RULE_NOT_MET}), con la hora de la
 * apertura. El vencimiento, el estado del desafío y la cohorte los mira {@code challenges}.
 *
 * <p>Corre en la transacción de {@code challenges}, con el resultado del alumno bloqueado. No escribe ni bloquea: lee el
 * camino y los resultados confirmados ({@code plan.md}, "La apertura no bloquea nada"); un cambio de regla que llega a
 * la vez se ve en la próxima apertura.
 */
@Service
public class RoadmapOpeningCondition implements AttemptOpeningCondition {

	private final Nodes nodes;
	private final ProgressReader reader;

	RoadmapOpeningCondition(Nodes nodes, ProgressReader reader) {
		this.nodes = nodes;
		this.reader = reader;
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public OpeningDecision check(OpeningRequest request) {
		Optional<Node> node = nodes.findByChallengeId(request.challengeId());
		if (node.isEmpty()) {
			return OpeningDecision.allow();
		}
		ProgressReader.Snapshot snapshot = reader.readRoadmap(node.get().roadmapId(), request.cohortId(),
				request.studentId());
		String denial = ProgressEvaluator.evaluate(snapshot.inputs(), request.at()).nodes().get(node.get().id())
				.denial();
		return denial == null ? OpeningDecision.allow() : OpeningDecision.deny(denial);
	}
}
