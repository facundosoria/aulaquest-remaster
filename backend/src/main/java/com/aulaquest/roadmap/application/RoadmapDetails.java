package com.aulaquest.roadmap.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.challenges.spi.ChallengeStatus;
import com.aulaquest.challenges.spi.ChallengeSummary;
import com.aulaquest.roadmap.domain.LivesPolicy;
import com.aulaquest.roadmap.domain.Node;
import com.aulaquest.roadmap.domain.NodeType;
import com.aulaquest.roadmap.domain.Section;
import com.aulaquest.roadmap.domain.rules.Rule;

/** El camino de una cohorte con sus reglas, como lo ve el personal. Sin secciones si la cohorte no tiene camino. */
public record RoadmapDetails(UUID cohortId, List<SectionDetails> sections) {

	public record SectionDetails(UUID id, String name, int position, Instant availableFrom, Rule.Group rule,
			List<NodeDetails> nodes) {

		static SectionDetails of(Section section, List<NodeDetails> nodes) {
			return new SectionDetails(section.id(), section.name(), section.position(), section.availableFrom(),
					section.rule(), List.copyOf(nodes));
		}
	}

	/** @param challenge lo que dice {@code challenges} del desafío, o {@code null} en un contenido */
	public record NodeDetails(UUID id, UUID sectionId, NodeType type, String title, String description,
			String resourceUrl, UUID challengeId, LivesPolicy livesPolicy, int position, Instant availableFrom,
			Rule.Group rule, ChallengeInfo challenge) {

		static NodeDetails of(Node node, ChallengeSummary summary) {
			return new NodeDetails(node.id(), node.sectionId(), node.type(), node.title(), node.description(),
					node.resourceUrl(), node.challengeId(), node.livesPolicy(), node.position(), node.availableFrom(),
					node.rule(), summary == null ? null : ChallengeInfo.of(summary));
		}
	}

	/** El cierre y la obligatoriedad son del desafío: el camino los muestra y no los copia. */
	public record ChallengeInfo(String title, ChallengeStatus status, boolean mandatory, Instant dueAt) {

		static ChallengeInfo of(ChallengeSummary summary) {
			return new ChallengeInfo(summary.title(), summary.status(), summary.mandatory(), summary.dueAt());
		}
	}
}
