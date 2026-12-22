package com.aulaquest.roadmap.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.roadmap.domain.LivesPolicy;
import com.aulaquest.roadmap.domain.NodeType;
import com.aulaquest.roadmap.domain.rules.LevelCurve;
import com.aulaquest.roadmap.domain.rules.NodeState;

/** El camino de un alumno con su estado, su XP y su nivel. Sin secciones si la cohorte no tiene camino. */
public record StudentRoadmap(UUID cohortId, UUID studentId, Xp xp, LevelCurve.Level level, List<SectionView> sections) {

	/** @param challenges la de sus intentos (cuenta para las reglas); {@code credited}, la de otros módulos */
	public record Xp(long challenges, long credited, long total) {
	}

	/** Lo que falta para abrir: nodos por aprobar, secciones por completar y XP, con el motivo. */
	public record Missing(List<UUID> nodes, List<UUID> sections, long xp, String reason) {

		static Missing of(ProgressEvaluator.Gap gap) {
			return gap == null ? null : new Missing(gap.nodes(), gap.sections(), gap.xp(), gap.reason());
		}
	}

	/** @param missing lo que falta si está {@code LOCKED} */
	public record SectionView(UUID id, String name, int position, Instant availableFrom, NodeState.Section state,
			boolean complete, Missing missing, List<NodeView> nodes) {
	}

	/**
	 * Un nodo de contenido fuera de {@code AVAILABLE} no lleva {@code description} ni {@code resourceUrl}: si se mostraran,
	 * la regla no cerraría nada.
	 *
	 * @param mandatory y {@code dueAt} son del desafío ({@code null} en un contenido)
	 * @param missing lo que falta si está {@code LOCKED}
	 */
	public record NodeView(UUID id, NodeType type, String title, String description, String resourceUrl,
			UUID challengeId, Boolean mandatory, Instant dueAt, LivesPolicy livesPolicy, NodeState state,
			Missing missing) {
	}
}
