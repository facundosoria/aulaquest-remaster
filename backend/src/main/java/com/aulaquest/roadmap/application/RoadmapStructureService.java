package com.aulaquest.roadmap.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.aulaquest.challenges.spi.ChallengeDirectory;
import com.aulaquest.challenges.spi.ChallengeStatus;
import com.aulaquest.challenges.spi.ChallengeSummary;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.roadmap.application.RoadmapDetails.NodeDetails;
import com.aulaquest.roadmap.application.RoadmapDetails.SectionDetails;
import com.aulaquest.roadmap.domain.LivesPolicy;
import com.aulaquest.roadmap.domain.Node;
import com.aulaquest.roadmap.domain.NodeType;
import com.aulaquest.roadmap.domain.Roadmap;
import com.aulaquest.roadmap.domain.Section;
import com.aulaquest.roadmap.domain.port.Nodes;
import com.aulaquest.roadmap.domain.port.Roadmaps;
import com.aulaquest.roadmap.domain.port.RowLocks;
import com.aulaquest.roadmap.domain.port.Sections;
import com.aulaquest.roadmap.domain.rules.DependencyGraph;
import com.aulaquest.roadmap.domain.rules.RoadmapLimits;
import com.aulaquest.roadmap.domain.rules.Rule;
import com.aulaquest.roadmap.domain.rules.RuleParser;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * La estructura del camino de una cohorte: verla y crear, reemplazar y borrar secciones y nodos.
 *
 * <p><b>Toda escritura</b>, en este orden: toma el camino ({@link RowLocks#lockRoadmapOf}, {@code SELECT … FOR
 * UPDATE} y releído); revisa el acceso y que la cohorte no esté archivada ({@link RoadmapAccess#requireWrite}, que la
 * toma para compartir); lee las secciones y los nodos del camino (por primera vez en la transacción: lo que ve es lo de
 * después de esperar); le pregunta a {@code challenges} por el desafío nuevo (de la base, después de esperar); revisa
 * topes, referencias de las reglas y ciclos sobre el camino propuesto; y recién ahí toma la hora y guarda. Dos
 * ediciones que juntas cerrarían un ciclo se esperan en el bloqueo del camino y la segunda ve la primera (criterio 6).
 * Para saber qué camino bloquear, una sección o un nodo se busca sin cargarlo ({@code findCohortIdById}).
 *
 * <p>La primera sección crea el camino ({@link RoadmapOpener}) después de revisar, en una transacción de solo lectura,
 * que quien pide puede escribir y que lo que pide está dentro de los topes.
 */
@Service
public class RoadmapStructureService {

	private final Roadmaps roadmaps;
	private final Sections sections;
	private final Nodes nodes;
	private final RowLocks locks;
	private final RoadmapAccess access;
	private final RoadmapOpener opener;
	private final ChallengeDirectory challenges;
	private final ChallengeCatalog catalog;
	private final TransactionTemplate transaction;
	private final TransactionTemplate readOnly;
	private final Clock clock;

	RoadmapStructureService(Roadmaps roadmaps, Sections sections, Nodes nodes, RowLocks locks, RoadmapAccess access,
			RoadmapOpener opener, ChallengeDirectory challenges, ChallengeCatalog catalog,
			PlatformTransactionManager transactions, Clock clock) {
		this.roadmaps = roadmaps;
		this.sections = sections;
		this.nodes = nodes;
		this.locks = locks;
		this.access = access;
		this.opener = opener;
		this.challenges = challenges;
		this.catalog = catalog;
		this.transaction = new TransactionTemplate(transactions);
		this.readOnly = new TransactionTemplate(transactions);
		this.readOnly.setReadOnly(true);
		this.clock = clock;
	}

	/** El camino de la cohorte con sus reglas; sin secciones si no tiene. */
	public RoadmapDetails view(AuthenticatedUser user, UUID cohortId) {
		return readOnly.execute(status -> {
			access.requireRead(cohortId, user);
			Optional<Roadmap> roadmap = roadmaps.findByCohortId(cohortId);
			if (roadmap.isEmpty()) {
				return new RoadmapDetails(cohortId, List.of());
			}
			List<Section> allSections = sections.findByRoadmapIdOrderByPositionAscIdAsc(roadmap.get().id());
			List<Node> allNodes = nodes.findByRoadmapIdOrderByPositionAscIdAsc(roadmap.get().id());
			Map<UUID, ChallengeSummary> summaries = catalog.of(cohortId,
					allNodes.stream().map(Node::challengeId).filter(Objects::nonNull).toList());
			Map<UUID, List<NodeDetails>> bySection = new LinkedHashMap<>();
			for (Node node : allNodes) {
				bySection.computeIfAbsent(node.sectionId(), id -> new ArrayList<>())
						.add(NodeDetails.of(node, node.challengeId() == null ? null : summaries.get(node.challengeId())));
			}
			return new RoadmapDetails(cohortId, allSections.stream()
					.map(section -> SectionDetails.of(section, bySection.getOrDefault(section.id(), List.of())))
					.toList());
		});
	}

	/** Crea una sección; la primera crea el camino. */
	public SectionDetails createSection(AuthenticatedUser user, UUID cohortId, SectionInput input) {
		readOnly.executeWithoutResult(status -> {
			access.requireWritable(cohortId, user);
			sectionValues(input);
		});
		opener.ensure(cohortId);
		return transaction.execute(status -> {
			Locked locked = lock(user, cohortId);
			RoadmapLimits.roomForSection(locked.sections().size());
			SectionValues values = sectionValues(input);
			UUID provisional = UUID.randomUUID();
			locked.check(values.rule(), provisional);
			locked.assertNoCycle(provisional, values.rule(), null);
			Instant now = now();
			Section section = sections.saveAndFlush(new Section(locked.roadmap().id(), values.name(), values.position(),
					values.availableFrom(), values.rule(), now));
			locked.roadmap().touch(now);
			return SectionDetails.of(section, List.of());
		});
	}

	/** Reemplaza una sección entera: lo que no viene queda sin valor. */
	public SectionDetails replaceSection(AuthenticatedUser user, UUID sectionId, SectionInput input) {
		return transaction.execute(status -> {
			Locked locked = lock(user, cohortOfSection(sectionId));
			Section section = locked.section(sectionId);
			SectionValues values = sectionValues(input);
			locked.check(values.rule(), sectionId);
			locked.assertNoCycle(sectionId, values.rule(), null);
			Instant now = now();
			section.replace(values.name(), values.position(), values.availableFrom(), values.rule(), now);
			sections.saveAndFlush(section);
			locked.roadmap().touch(now);
			List<Node> inSection = locked.nodes().stream().filter(node -> node.sectionId().equals(sectionId)).toList();
			Map<UUID, ChallengeSummary> summaries = catalog.of(locked.roadmap().cohortId(),
					inSection.stream().map(Node::challengeId).filter(Objects::nonNull).toList());
			return SectionDetails.of(section, inSection.stream()
					.map(node -> NodeDetails.of(node, node.challengeId() == null ? null : summaries.get(node.challengeId())))
					.toList());
		});
	}

	/** Borra una sección vacía que ninguna regla nombra. */
	public void deleteSection(AuthenticatedUser user, UUID sectionId) {
		transaction.executeWithoutResult(status -> {
			Locked locked = lock(user, cohortOfSection(sectionId));
			Section section = locked.section(sectionId);
			locked.assertNotReferenced(new Rule.SectionLeaf(sectionId));
			if (locked.nodes().stream().anyMatch(node -> node.sectionId().equals(sectionId))) {
				throw new ProblemException(ProblemType.SECTION_NOT_EMPTY, "La sección tiene nodos: hay que borrarlos o moverlos antes.");
			}
			sections.delete(section);
			locked.roadmap().touch(now());
		});
	}

	/** Crea un nodo en una sección. */
	public NodeDetails createNode(AuthenticatedUser user, UUID sectionId, NodeInput input) {
		if (input.sectionId() != null && !input.sectionId().equals(sectionId)) {
			throw invalid("El sectionId del cuerpo no es el de la ruta.");
		}
		return transaction.execute(status -> {
			Locked locked = lock(user, cohortOfSection(sectionId));
			locked.section(sectionId);
			RoadmapLimits.roomForNode(locked.nodes().size());
			NodeType type = required(input.type(), "El tipo del nodo es CONTENT o CHALLENGE.");
			if ((type == NodeType.CHALLENGE) != (input.challengeId() != null)) {
				throw invalid("Un nodo de desafío lleva challengeId y uno de contenido no.");
			}
			Node.Content content = nodeContent(input, sectionId, type, locked);
			ChallengeSummary challenge = null;
			if (type == NodeType.CHALLENGE) {
				challenge = challengeToAdd(locked, input.challengeId());
			}
			UUID provisional = UUID.randomUUID();
			locked.check(content.rule(), provisional);
			locked.assertNoCycle(provisional, content.rule(), new DependencyGraph.NodeShape(provisional, sectionId,
					countsForSection(type, content.livesPolicy()), content.rule()));
			Instant now = now();
			Node node;
			try {
				node = nodes.saveAndFlush(new Node(locked.roadmap().id(), type, input.challengeId(), content, now));
			} catch (DataIntegrityViolationException alreadyThere) {
				// De respaldo: con el camino bloqueado, el desafío repetido ya se vio arriba.
				if (UniqueKeys.violated(alreadyThere, "roadmap_node_challenge_key")) {
					throw alreadyInRoadmap(null);
				}
				throw alreadyThere;
			}
			locked.roadmap().touch(now);
			return NodeDetails.of(node, challenge);
		});
	}

	/** Reemplaza un nodo: puede moverlo de sección; el tipo y el desafío no cambian. */
	public NodeDetails replaceNode(AuthenticatedUser user, UUID nodeId, NodeInput input) {
		return transaction.execute(status -> {
			Locked locked = lock(user, cohortOfNode(nodeId));
			Node node = locked.node(nodeId);
			if (input.type() != null && input.type() != node.type()) {
				throw invalid("El tipo de un nodo no cambia.");
			}
			if (input.challengeId() != null && !input.challengeId().equals(node.challengeId())) {
				throw invalid("El desafío de un nodo no cambia.");
			}
			UUID sectionId = required(input.sectionId(), "Falta sectionId: la sección del nodo.");
			if (locked.sections().stream().noneMatch(section -> section.id().equals(sectionId))) {
				throw invalid("La sección no es de este camino.");
			}
			Node.Content content = nodeContent(input, sectionId, node.type(), locked);
			if (content.livesPolicy() == LivesPolicy.RECOVERY && !node.isRecovery()) {
				locked.assertNotReferenced(new Rule.NodeLeaf(nodeId));
			}
			locked.check(content.rule(), nodeId);
			locked.assertNoCycle(nodeId, content.rule(), new DependencyGraph.NodeShape(nodeId, sectionId,
					countsForSection(node.type(), content.livesPolicy()), content.rule()));
			Instant now = now();
			node.replace(content, now);
			nodes.saveAndFlush(node);
			locked.roadmap().touch(now);
			ChallengeSummary challenge = node.challengeId() == null ? null
					: catalog.of(locked.roadmap().cohortId(), List.of(node.challengeId())).get(node.challengeId());
			return NodeDetails.of(node, challenge);
		});
	}

	/** Borra un nodo que ninguna regla nombra. */
	public void deleteNode(AuthenticatedUser user, UUID nodeId) {
		transaction.executeWithoutResult(status -> {
			Locked locked = lock(user, cohortOfNode(nodeId));
			Node node = locked.node(nodeId);
			locked.assertNotReferenced(new Rule.NodeLeaf(nodeId));
			nodes.delete(node);
			locked.roadmap().touch(now());
		});
	}

	// --- El camino bloqueado ---

	/** Bloquea el camino, revisa el acceso después de esperar y lee la estructura. */
	private Locked lock(AuthenticatedUser user, UUID cohortId) {
		Roadmap roadmap = locks.lockRoadmapOf(cohortId).orElseThrow(() -> notFound("No existe ese camino."));
		access.requireWrite(cohortId, user);
		return new Locked(roadmap, sections.findByRoadmapIdOrderByPositionAscIdAsc(roadmap.id()),
				nodes.findByRoadmapIdOrderByPositionAscIdAsc(roadmap.id()));
	}

	private UUID cohortOfSection(UUID sectionId) {
		return sections.findCohortIdById(sectionId).orElseThrow(() -> notFound("No existe esa sección."));
	}

	private UUID cohortOfNode(UUID nodeId) {
		return nodes.findCohortIdById(nodeId).orElseThrow(() -> notFound("No existe ese nodo."));
	}

	/** El camino bloqueado, con sus secciones y sus nodos leídos después del bloqueo. */
	private record Locked(Roadmap roadmap, List<Section> sections, List<Node> nodes) {

		Section section(UUID id) {
			return sections.stream().filter(section -> section.id().equals(id)).findFirst()
					.orElseThrow(() -> notFound("No existe esa sección."));
		}

		Node node(UUID id) {
			return nodes.stream().filter(node -> node.id().equals(id)).findFirst()
					.orElseThrow(() -> notFound("No existe ese nodo."));
		}

		/**
		 * Cada hoja de la regla nombra algo de este camino: un nodo de desafío que no es de recuperación, o una
		 * sección. Lo de otro camino (otra cohorte u organización) no existe acá: 400.
		 */
		void check(Rule.Group rule, UUID owner) {
			if (rule == null) {
				return;
			}
			Map<UUID, Node> byId = nodes.stream().collect(Collectors.toMap(Node::id, Function.identity()));
			for (Rule leaf : rule.leaves()) {
				switch (leaf) {
					case Rule.NodeLeaf node -> {
						Node named = byId.get(node.nodeId());
						if (named == null && !node.nodeId().equals(owner)) {
							throw invalid("La regla nombra un nodo que no es de este camino: " + node.nodeId());
						}
						if (named != null && named.type() != NodeType.CHALLENGE) {
							throw invalid("La regla nombra un nodo de contenido, que no se aprueba: " + node.nodeId());
						}
						if (named != null && named.isRecovery()) {
							throw invalid("La regla nombra un nodo de recuperación: " + node.nodeId());
						}
					}
					case Rule.SectionLeaf section -> {
						if (sections.stream().noneMatch(existing -> existing.id().equals(section.sectionId()))
								&& !section.sectionId().equals(owner)) {
							throw invalid("La regla nombra una sección que no es de este camino: " + section.sectionId());
						}
					}
					case Rule.Group group -> throw new IllegalStateException("leaves() no devuelve grupos");
				}
			}
		}

		/**
		 * Arma el grafo del camino con el cambio aplicado y busca un ciclo: 409 {@code rule-cycle}.
		 *
		 * @param owner la sección o el nodo que cambia (un id provisorio si es nuevo)
		 * @param rule su regla nueva
		 * @param node si lo que cambia es un nodo, cómo queda; {@code null} si es una sección
		 */
		void assertNoCycle(UUID owner, Rule.Group rule, DependencyGraph.NodeShape node) {
			List<DependencyGraph.SectionShape> sectionShapes = new ArrayList<>();
			boolean sectionFound = false;
			for (Section section : sections) {
				boolean changed = node == null && section.id().equals(owner);
				sectionFound |= changed;
				sectionShapes.add(new DependencyGraph.SectionShape(section.id(), changed ? rule : section.rule()));
			}
			if (node == null && !sectionFound) {
				sectionShapes.add(new DependencyGraph.SectionShape(owner, rule));
			}
			List<DependencyGraph.NodeShape> nodeShapes = new ArrayList<>();
			for (Node existing : nodes) {
				if (node == null || !existing.id().equals(owner)) {
					nodeShapes.add(new DependencyGraph.NodeShape(existing.id(), existing.sectionId(),
							countsForSection(existing.type(), existing.livesPolicy()), existing.rule()));
				}
			}
			if (node != null) {
				nodeShapes.add(node);
			}
			DependencyGraph.of(sectionShapes, nodeShapes).findCycle().ifPresent(cycle -> {
				throw new ProblemException(ProblemType.RULE_CYCLE, "La regla cierra un ciclo: nadie podría abrir esos pasos.",
						Map.of("cycle", cycle.stream().map(vertex -> Map.of("step", vertex.step().name(),
								"id", vertex.id().toString())).toList()));
			});
		}

		/** 409 {@code referenced-by-rule} si alguna regla del camino nombra esa hoja, con quién la nombra. */
		void assertNotReferenced(Rule leaf) {
			List<Map<String, String>> referencedBy = new ArrayList<>();
			for (Section section : sections) {
				if (names(section.rule(), leaf)) {
					referencedBy.add(Map.of("kind", "SECTION", "id", section.id().toString()));
				}
			}
			for (Node node : nodes) {
				if (names(node.rule(), leaf)) {
					referencedBy.add(Map.of("kind", "NODE", "id", node.id().toString()));
				}
			}
			if (!referencedBy.isEmpty()) {
				throw new ProblemException(ProblemType.REFERENCED_BY_RULE,
						"Lo nombra una regla del camino: hay que sacarlo de esa regla antes.", Map.of("referencedBy", referencedBy));
			}
		}

		private static boolean names(Rule.Group rule, Rule leaf) {
			return rule != null && rule.leaves().contains(leaf);
		}
	}

	// --- Lo que llega ---

	private record SectionValues(String name, int position, Instant availableFrom, Rule.Group rule) {
	}

	private static SectionValues sectionValues(SectionInput input) {
		return new SectionValues(RoadmapLimits.sectionName(input.name()), RoadmapLimits.position(input.position()),
				micros(input.availableFrom()), RuleParser.parse(input.rule()));
	}

	private static Node.Content nodeContent(NodeInput input, UUID sectionId, NodeType type, Locked locked) {
		LivesPolicy policy = input.livesPolicy() == null ? LivesPolicy.STANDARD : input.livesPolicy();
		if (policy == LivesPolicy.RECOVERY && type != NodeType.CHALLENGE) {
			throw invalid("La recuperación es solo de un nodo de desafío.");
		}
		return new Node.Content(sectionId, RoadmapLimits.nodeTitle(input.title()),
				RoadmapLimits.description(input.description()), RoadmapLimits.resourceUrl(input.resourceUrl()), policy,
				RoadmapLimits.position(input.position()), micros(input.availableFrom()), RuleParser.parse(input.rule()));
	}

	/** El desafío de un nodo nuevo: de la cohorte, no archivado y en ningún otro nodo del camino. */
	private ChallengeSummary challengeToAdd(Locked locked, UUID challengeId) {
		ChallengeSummary challenge = challenges.find(challengeId)
				.filter(summary -> summary.cohortId().equals(locked.roadmap().cohortId()))
				.orElseThrow(() -> invalid("El desafío no existe o no es de esta cohorte."));
		if (challenge.status() == ChallengeStatus.ARCHIVED) {
			throw invalid("El desafío está archivado.");
		}
		locked.nodes().stream().filter(node -> challengeId.equals(node.challengeId())).findFirst()
				.ifPresent(node -> {
					throw alreadyInRoadmap(node.id());
				});
		return challenge;
	}

	/** Completar una sección pide sus nodos de desafío que no son de recuperación (todos, obligatorios o no). */
	static boolean countsForSection(NodeType type, LivesPolicy policy) {
		return type == NodeType.CHALLENGE && policy != LivesPolicy.RECOVERY;
	}

	private static ProblemException alreadyInRoadmap(UUID nodeId) {
		return new ProblemException(ProblemType.CHALLENGE_ALREADY_IN_ROADMAP, "Ese desafío ya está en otro nodo del camino.",
				nodeId == null ? Map.of() : Map.of("nodeId", nodeId.toString()));
	}

	private static <T> T required(T value, String detail) {
		if (value == null) {
			throw invalid(detail);
		}
		return value;
	}

	private static Instant micros(Instant instant) {
		return instant == null ? null : instant.truncatedTo(ChronoUnit.MICROS);
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}

	private static ProblemException notFound(String detail) {
		return new ProblemException(ProblemType.NOT_FOUND, detail);
	}

	/** En microsegundos, como lo guarda PostgreSQL; después de lo último que se espera. */
	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}
}
