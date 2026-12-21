package com.aulaquest.roadmap.api.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.roadmap.application.StudentRoadmap;
import com.aulaquest.roadmap.domain.LivesPolicy;
import com.aulaquest.roadmap.domain.NodeType;
import com.aulaquest.roadmap.domain.rules.NodeState;

/** El camino de un alumno con su estado, su XP y su nivel ({@code plan.md}, "Contratos"). */
public record StudentRoadmapResponse(UUID cohortId, UUID studentId, XpResponse xp, LevelResponse level,
		List<SectionResponse> sections) {

	public static StudentRoadmapResponse of(StudentRoadmap roadmap) {
		var level = roadmap.level();
		return new StudentRoadmapResponse(roadmap.cohortId(), roadmap.studentId(),
				new XpResponse(roadmap.xp().challenges(), roadmap.xp().credited(), roadmap.xp().total()),
				new LevelResponse(level.level(), level.xpRequired(), level.nextLevelXp(), level.xpToNextLevel(),
						level.maxLevel()),
				roadmap.sections().stream().map(SectionResponse::of).toList());
	}

	public record XpResponse(long challenges, long credited, long total) {
	}

	public record LevelResponse(int level, long xpRequired, Long nextLevelXp, Long xpToNextLevel, boolean maxLevel) {
	}

	public record MissingResponse(List<UUID> nodes, List<UUID> sections, long xp, String reason) {

		static MissingResponse of(StudentRoadmap.Missing missing) {
			return missing == null ? null
					: new MissingResponse(missing.nodes(), missing.sections(), missing.xp(), missing.reason());
		}
	}

	public record SectionResponse(UUID id, String name, int position, Instant availableFrom, NodeState.Section state,
			boolean complete, MissingResponse missing, List<NodeResponse> nodes) {

		static SectionResponse of(StudentRoadmap.SectionView section) {
			return new SectionResponse(section.id(), section.name(), section.position(), section.availableFrom(),
					section.state(), section.complete(), MissingResponse.of(section.missing()),
					section.nodes().stream().map(NodeResponse::of).toList());
		}
	}

	public record NodeResponse(UUID id, NodeType type, String title, String description, String resourceUrl,
			UUID challengeId, Boolean mandatory, Instant dueAt, LivesPolicy livesPolicy, NodeState state,
			MissingResponse missing) {

		static NodeResponse of(StudentRoadmap.NodeView node) {
			return new NodeResponse(node.id(), node.type(), node.title(), node.description(), node.resourceUrl(),
					node.challengeId(), node.mandatory(), node.dueAt(), node.livesPolicy(), node.state(),
					MissingResponse.of(node.missing()));
		}
	}
}
