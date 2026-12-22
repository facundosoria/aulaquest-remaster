package com.aulaquest.roadmap.api.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.challenges.spi.ChallengeStatus;
import com.aulaquest.roadmap.application.RoadmapDetails;
import com.aulaquest.roadmap.application.RoadmapDetails.NodeDetails;
import com.aulaquest.roadmap.application.RoadmapDetails.SectionDetails;
import com.aulaquest.roadmap.domain.LivesPolicy;
import com.aulaquest.roadmap.domain.NodeType;
import com.aulaquest.roadmap.domain.rules.Rule;
import com.aulaquest.roadmap.domain.rules.RuleParser;
import tools.jackson.databind.JsonNode;

/** El camino de una cohorte con sus reglas. */
public record RoadmapResponse(UUID cohortId, List<SectionResponse> sections) {

	public static RoadmapResponse of(RoadmapDetails details) {
		return new RoadmapResponse(details.cohortId(), details.sections().stream().map(SectionResponse::of).toList());
	}

	public record SectionResponse(UUID id, String name, int position, Instant availableFrom, JsonNode rule,
			List<NodeResponse> nodes) {

		public static SectionResponse of(SectionDetails section) {
			return new SectionResponse(section.id(), section.name(), section.position(), section.availableFrom(),
					json(section.rule()), section.nodes().stream().map(NodeResponse::of).toList());
		}
	}

	public record NodeResponse(UUID id, UUID sectionId, NodeType type, String title, String description,
			String resourceUrl, UUID challengeId, LivesPolicy livesPolicy, int position, Instant availableFrom,
			JsonNode rule, ChallengeResponse challenge) {

		public static NodeResponse of(NodeDetails node) {
			return new NodeResponse(node.id(), node.sectionId(), node.type(), node.title(), node.description(),
					node.resourceUrl(), node.challengeId(), node.livesPolicy(), node.position(), node.availableFrom(),
					json(node.rule()), node.challenge() == null ? null : new ChallengeResponse(node.challenge().title(),
							node.challenge().status(), node.challenge().mandatory(), node.challenge().dueAt()));
		}
	}

	public record ChallengeResponse(String title, ChallengeStatus status, boolean mandatory, Instant dueAt) {
	}

	static JsonNode json(Rule.Group rule) {
		return rule == null ? null : RuleParser.toJson(rule);
	}
}
