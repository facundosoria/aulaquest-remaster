package com.aulaquest.roadmap.application;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.administration.spi.ParameterKeys;
import com.aulaquest.administration.spi.Parameters;
import com.aulaquest.challenges.spi.ChallengeSummary;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.roadmap.application.StudentRoadmap.Missing;
import com.aulaquest.roadmap.application.StudentRoadmap.NodeView;
import com.aulaquest.roadmap.application.StudentRoadmap.SectionView;
import com.aulaquest.roadmap.domain.Node;
import com.aulaquest.roadmap.domain.NodeType;
import com.aulaquest.roadmap.domain.Section;
import com.aulaquest.roadmap.domain.port.XpCreditLedger;
import com.aulaquest.roadmap.domain.rules.LevelCurve;
import com.aulaquest.roadmap.domain.rules.NodeState;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * El camino de un alumno con su estado, su XP y su nivel: el suyo o, para el personal, el de un alumno. Se calcula al
 * leer ({@link ProgressReader} y {@link ProgressEvaluator}), en una transacción de solo lectura y sin bloquear: la hora
 * se toma después de leer.
 */
@Service
public class ProgressService {

	private final RoadmapAccess access;
	private final ProgressReader reader;
	private final XpCreditLedger credits;
	private final Parameters parameters;
	private final TransactionTemplate readOnly;
	private final Clock clock;

	ProgressService(RoadmapAccess access, ProgressReader reader, XpCreditLedger credits, Parameters parameters,
			PlatformTransactionManager transactions, Clock clock) {
		this.access = access;
		this.reader = reader;
		this.credits = credits;
		this.parameters = parameters;
		this.readOnly = new TransactionTemplate(transactions);
		this.readOnly.setReadOnly(true);
		this.clock = clock;
	}

	/** El de quien pide: el alumno validado de la cohorte. */
	public StudentRoadmap mine(AuthenticatedUser user, UUID cohortId) {
		return readOnly.execute(status -> {
			access.requireOwnProgress(cohortId, user);
			return build(cohortId, user.accountId());
		});
	}

	/** El de un alumno de la cohorte, para el personal. */
	public StudentRoadmap ofStudent(AuthenticatedUser user, UUID cohortId, UUID studentId) {
		return readOnly.execute(status -> {
			access.requireStudentProgress(cohortId, studentId, user);
			return build(cohortId, studentId);
		});
	}

	/** La XP de un alumno: la de sus intentos y la acreditada. */
	StudentRoadmap.Xp xp(long challengeXp, UUID cohortId, UUID studentId) {
		long credited = credits.sumXp(cohortId, studentId);
		return new StudentRoadmap.Xp(challengeXp, credited, challengeXp + credited);
	}

	/** El nivel con la curva {@code PAR-09} vigente de la organización. */
	LevelCurve.Level level(long totalXp) {
		return LevelCurve.of(parameters.effective(ParameterKeys.LEVEL_CURVE, Map.class)).levelFor(totalXp);
	}

	private StudentRoadmap build(UUID cohortId, UUID studentId) {
		ProgressReader.Snapshot snapshot = reader.read(cohortId, studentId);
		StudentRoadmap.Xp xp = xp(snapshot.challengeXp(), cohortId, studentId);
		LevelCurve.Level level = level(xp.total());
		Instant now = clock.instant();
		ProgressEvaluator.Progress progress = ProgressEvaluator.evaluate(snapshot.inputs(), now);

		Map<UUID, List<NodeView>> bySection = new LinkedHashMap<>();
		for (Node node : snapshot.nodes()) {
			bySection.computeIfAbsent(node.sectionId(), id -> new ArrayList<>())
					.add(nodeView(node, node.challengeId() == null ? null : snapshot.challenges().get(node.challengeId()),
							progress.nodes().get(node.id())));
		}
		List<SectionView> sections = new ArrayList<>();
		for (Section section : snapshot.sections()) {
			ProgressEvaluator.SectionProgress state = progress.sections().get(section.id());
			sections.add(new SectionView(section.id(), section.name(), section.position(), section.availableFrom(),
					state.state(), state.complete(), Missing.of(state.missing()),
					List.copyOf(bySection.getOrDefault(section.id(), List.of()))));
		}
		return new StudentRoadmap(cohortId, studentId, xp, level, List.copyOf(sections));
	}

	private static NodeView nodeView(Node node, ChallengeSummary challenge, ProgressEvaluator.NodeProgress progress) {
		boolean hidden = node.type() == NodeType.CONTENT && progress.state() != NodeState.AVAILABLE;
		return new NodeView(node.id(), node.type(), node.title(), hidden ? null : node.description(),
				hidden ? null : node.resourceUrl(), node.challengeId(), challenge == null ? null : challenge.mandatory(),
				challenge == null ? null : challenge.dueAt(), node.livesPolicy(), progress.state(),
				Missing.of(progress.missing()));
	}
}
