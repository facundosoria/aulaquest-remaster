package com.aulaquest.roadmap.domain.rules;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * El grafo de lo que pide cada paso del camino, para no guardar una regla que cierre un ciclo (un ciclo deja nodos que
 * nadie puede abrir). Como el viejo ({@code services/roadmap/src/main/java/com/utn/tpi/roadmap/services/DependencyGraphService.java:31-42}
 * y {@code :91-99}), sin subsecciones:
 *
 * <ul>
 *   <li>completar un nodo pide <b>entrar a su sección</b> y cada hoja de su regla;</li>
 *   <li>entrar a una sección pide cada hoja de la regla de la sección;</li>
 *   <li>completar una sección pide entrar a ella y completar cada uno de sus nodos de desafío que no son de
 *       recuperación. <i>Cambia</i>: todos, obligatorios o no; el viejo usaba los obligatorios
 *       ({@code CompletionCountability.java:18-20}), pero la obligatoriedad la cambia {@code challenges} sin avisar
 *       y con eso podía quedar un ciclo guardado ({@code plan.md}, "Decisiones");</li>
 *   <li>una hoja de nodo apunta a "completar el nodo"; una de sección, a "completar la sección".</li>
 * </ul>
 *
 * <p>Se arma con el camino <b>propuesto</b> (lo guardado con el cambio aplicado) y se busca un ciclo con un recorrido
 * en profundidad, sin recursión: un camino tiene hasta 50 secciones y 500 nodos.
 */
public final class DependencyGraph {

	/** Qué paso es un vértice. */
	public enum Step {
		COMPLETE_NODE,
		ENTER_SECTION,
		COMPLETE_SECTION
	}

	/** Un vértice: un paso de un nodo o de una sección. */
	public record Vertex(Step step, UUID id) {
	}

	/** Una sección del camino propuesto. */
	public record SectionShape(UUID id, Rule.Group rule) {
	}

	/**
	 * Un nodo del camino propuesto.
	 *
	 * @param countsForSection si completar su sección lo pide: es de desafío y no es de recuperación
	 */
	public record NodeShape(UUID id, UUID sectionId, boolean countsForSection, Rule.Group rule) {
	}

	private final Map<Vertex, Set<Vertex>> edges = new LinkedHashMap<>();

	private DependencyGraph() {
	}

	/**
	 * Arma el grafo de un camino. Una hoja que nombra algo que no está en el camino queda como un vértice sin salida
	 * (no puede cerrar un ciclo); quien guarda ya la rechazó antes con 400.
	 */
	public static DependencyGraph of(Collection<SectionShape> sections, Collection<NodeShape> nodes) {
		DependencyGraph graph = new DependencyGraph();
		Map<UUID, List<NodeShape>> nodesBySection = new HashMap<>();
		for (NodeShape node : nodes) {
			nodesBySection.computeIfAbsent(node.sectionId(), id -> new ArrayList<>()).add(node);
		}
		for (SectionShape section : sections) {
			Vertex enter = new Vertex(Step.ENTER_SECTION, section.id());
			Vertex complete = new Vertex(Step.COMPLETE_SECTION, section.id());
			graph.vertex(enter);
			graph.edge(complete, enter);
			graph.ruleEdges(enter, section.rule());
			for (NodeShape node : nodesBySection.getOrDefault(section.id(), List.of())) {
				if (node.countsForSection()) {
					graph.edge(complete, new Vertex(Step.COMPLETE_NODE, node.id()));
				}
			}
		}
		for (NodeShape node : nodes) {
			Vertex complete = new Vertex(Step.COMPLETE_NODE, node.id());
			graph.edge(complete, new Vertex(Step.ENTER_SECTION, node.sectionId()));
			graph.ruleEdges(complete, node.rule());
		}
		return graph;
	}

	/** Un ciclo, del primer vértice al que vuelve, o vacío si no hay. */
	public Optional<List<Vertex>> findCycle() {
		Set<Vertex> done = new LinkedHashSet<>();
		for (Vertex start : edges.keySet()) {
			if (done.contains(start)) {
				continue;
			}
			// Recorrido en profundidad con pila explícita: el camino actual y, por cada vértice, sus vecinos por ver.
			LinkedHashSet<Vertex> path = new LinkedHashSet<>();
			Deque<Iterator<Vertex>> pending = new ArrayDeque<>();
			Deque<Vertex> stack = new ArrayDeque<>();
			path.add(start);
			stack.push(start);
			pending.push(neighbours(start).iterator());
			while (!stack.isEmpty()) {
				Iterator<Vertex> next = pending.peek();
				if (!next.hasNext()) {
					Vertex finished = stack.pop();
					pending.pop();
					path.remove(finished);
					done.add(finished);
					continue;
				}
				Vertex neighbour = next.next();
				if (path.contains(neighbour)) {
					return Optional.of(cycleFrom(path, neighbour));
				}
				if (!done.contains(neighbour)) {
					path.add(neighbour);
					stack.push(neighbour);
					pending.push(neighbours(neighbour).iterator());
				}
			}
		}
		return Optional.empty();
	}

	/** Lo que pide directamente un vértice. */
	public Set<Vertex> neighbours(Vertex vertex) {
		return edges.getOrDefault(vertex, Set.of());
	}

	private static List<Vertex> cycleFrom(LinkedHashSet<Vertex> path, Vertex repeated) {
		List<Vertex> cycle = new ArrayList<>();
		boolean inCycle = false;
		for (Vertex vertex : path) {
			inCycle = inCycle || vertex.equals(repeated);
			if (inCycle) {
				cycle.add(vertex);
			}
		}
		cycle.add(repeated);
		return cycle;
	}

	private void ruleEdges(Vertex from, Rule.Group rule) {
		if (rule == null) {
			return;
		}
		for (Rule leaf : rule.leaves()) {
			switch (leaf) {
				case Rule.NodeLeaf node -> edge(from, new Vertex(Step.COMPLETE_NODE, node.nodeId()));
				case Rule.SectionLeaf section -> edge(from, new Vertex(Step.COMPLETE_SECTION, section.sectionId()));
				case Rule.Group group -> throw new IllegalStateException("leaves() no devuelve grupos");
			}
		}
	}

	private void vertex(Vertex vertex) {
		edges.computeIfAbsent(vertex, key -> new LinkedHashSet<>());
	}

	private void edge(Vertex from, Vertex to) {
		vertex(from);
		vertex(to);
		edges.get(from).add(to);
	}
}
