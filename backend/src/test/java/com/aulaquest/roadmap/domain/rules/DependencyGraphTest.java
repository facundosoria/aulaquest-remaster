package com.aulaquest.roadmap.domain.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.aulaquest.roadmap.domain.rules.DependencyGraph.NodeShape;
import com.aulaquest.roadmap.domain.rules.DependencyGraph.SectionShape;
import com.aulaquest.roadmap.domain.rules.DependencyGraph.Step;
import com.aulaquest.roadmap.domain.rules.DependencyGraph.Vertex;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Cada ciclo del criterio 5 y los caminos que no lo son. */
class DependencyGraphTest {

	private final UUID s1 = UUID.randomUUID();
	private final UUID s2 = UUID.randomUUID();
	private final UUID a = UUID.randomUUID();
	private final UUID b = UUID.randomUUID();

	@Test
	void a_pide_b_y_b_pide_a_es_un_ciclo() {
		DependencyGraph graph = DependencyGraph.of(List.of(new SectionShape(s1, null)),
				List.of(challenge(a, s1, needsNode(b)), challenge(b, s1, needsNode(a))));

		List<Vertex> cycle = graph.findCycle().orElseThrow();

		assertThat(cycle).contains(new Vertex(Step.COMPLETE_NODE, a), new Vertex(Step.COMPLETE_NODE, b));
		assertThat(cycle.getFirst()).isEqualTo(cycle.getLast());
	}

	@Test
	void un_nodo_de_desafio_que_pide_completar_su_propia_seccion_es_un_ciclo() {
		DependencyGraph graph = DependencyGraph.of(List.of(new SectionShape(s1, null)),
				List.of(challenge(a, s1, needsSection(s1))));

		assertThat(graph.findCycle()).isPresent();
	}

	@Test
	void s2_pide_s1_y_un_nodo_de_s1_pide_s2_es_un_ciclo() {
		DependencyGraph graph = DependencyGraph.of(
				List.of(new SectionShape(s1, null), new SectionShape(s2, needsSection(s1))),
				List.of(challenge(a, s1, needsSection(s2))));

		assertThat(graph.findCycle().orElseThrow()).contains(new Vertex(Step.ENTER_SECTION, s2),
				new Vertex(Step.COMPLETE_SECTION, s1), new Vertex(Step.COMPLETE_NODE, a));
	}

	@Test
	void una_seccion_que_pide_uno_de_sus_propios_nodos_es_un_ciclo_por_la_arista_del_nodo_a_su_seccion() {
		// Entrar a s1 pide aprobar a, y completar a pide entrar a s1.
		DependencyGraph graph = DependencyGraph.of(List.of(new SectionShape(s1, needsNode(a))),
				List.of(challenge(a, s1, null)));

		assertThat(graph.findCycle()).isPresent();
	}

	@Test
	void un_camino_en_cadena_no_tiene_ciclo() {
		DependencyGraph graph = DependencyGraph.of(
				List.of(new SectionShape(s1, null), new SectionShape(s2, needsSection(s1))),
				List.of(challenge(a, s1, null), challenge(b, s2, needsNode(a))));

		assertThat(graph.findCycle()).isEmpty();
	}

	@Test
	void la_recuperacion_y_el_contenido_no_cuentan_para_completar_la_seccion() {
		// Un nodo de recuperación de s1 que pide completar s1 no es un ciclo: completar s1 no lo pide.
		DependencyGraph recovery = DependencyGraph.of(List.of(new SectionShape(s1, null)),
				List.of(new NodeShape(a, s1, false, needsSection(s1))));
		assertThat(recovery.findCycle()).isEmpty();
		// Un nodo de desafío optativo sí cuenta (todos los de desafío, obligatorios o no).
		DependencyGraph optional = DependencyGraph.of(List.of(new SectionShape(s1, null)),
				List.of(new NodeShape(a, s1, true, needsSection(s1))));
		assertThat(optional.findCycle()).isPresent();
	}

	@Test
	void completar_un_nodo_pide_entrar_a_su_seccion() {
		DependencyGraph graph = DependencyGraph.of(List.of(new SectionShape(s1, null)), List.of(challenge(a, s1, null)));

		assertThat(graph.neighbours(new Vertex(Step.COMPLETE_NODE, a))).contains(new Vertex(Step.ENTER_SECTION, s1));
		assertThat(graph.neighbours(new Vertex(Step.COMPLETE_SECTION, s1)))
				.containsExactlyInAnyOrder(new Vertex(Step.ENTER_SECTION, s1), new Vertex(Step.COMPLETE_NODE, a));
	}

	@Test
	void un_camino_de_500_nodos_en_cadena_se_recorre_sin_desbordar_la_pila() {
		List<NodeShape> nodes = new ArrayList<>();
		UUID previous = null;
		for (int i = 0; i < 500; i++) {
			UUID id = UUID.randomUUID();
			nodes.add(challenge(id, s1, previous == null ? null : needsNode(previous)));
			previous = id;
		}
		assertThat(DependencyGraph.of(List.of(new SectionShape(s1, null)), nodes).findCycle()).isEmpty();
		nodes.set(0, challenge(nodes.getFirst().id(), s1, needsNode(previous)));
		assertThat(DependencyGraph.of(List.of(new SectionShape(s1, null)), nodes).findCycle()).isPresent();
	}

	private static NodeShape challenge(UUID id, UUID section, Rule.Group rule) {
		return new NodeShape(id, section, true, rule);
	}

	private static Rule.Group needsNode(UUID node) {
		return new Rule.Group(Rule.Op.AND, null, List.of(new Rule.NodeLeaf(node)));
	}

	private static Rule.Group needsSection(UUID section) {
		return new Rule.Group(Rule.Op.AND, null, List.of(new Rule.SectionLeaf(section)));
	}
}
