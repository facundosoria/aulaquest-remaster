package com.aulaquest.roadmap.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.roadmap.domain.rules.Rule;
import com.aulaquest.roadmap.spi.XpSource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Los {@code CHECK} de {@code roadmap_node} (tipo, desafío y política) reflejados en la entity, y el tope del crédito. */
class NodeTest {

	private static final Instant NOW = Instant.parse("2026-12-21T12:00:00Z");
	private final UUID roadmap = UUID.randomUUID();
	private final UUID section = UUID.randomUUID();

	@Test
	void un_nodo_de_desafio_lleva_su_desafio_y_uno_de_contenido_no() {
		UUID challenge = UUID.randomUUID();
		assertThat(new Node(roadmap, NodeType.CHALLENGE, challenge, content(LivesPolicy.STANDARD), NOW).challengeId())
				.isEqualTo(challenge);
		assertThat(new Node(roadmap, NodeType.CONTENT, null, content(LivesPolicy.STANDARD), NOW).challengeId()).isNull();

		assertThatThrownBy(() -> new Node(roadmap, NodeType.CHALLENGE, null, content(LivesPolicy.STANDARD), NOW))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Node(roadmap, NodeType.CONTENT, challenge, content(LivesPolicy.STANDARD), NOW))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void la_recuperacion_es_solo_de_un_nodo_de_desafio_tambien_al_reemplazar() {
		assertThat(new Node(roadmap, NodeType.CHALLENGE, UUID.randomUUID(), content(LivesPolicy.RECOVERY), NOW)
				.isRecovery()).isTrue();
		assertThatThrownBy(() -> new Node(roadmap, NodeType.CONTENT, null, content(LivesPolicy.RECOVERY), NOW))
				.isInstanceOf(IllegalArgumentException.class);

		Node node = new Node(roadmap, NodeType.CONTENT, null, content(LivesPolicy.STANDARD), NOW);
		assertThatThrownBy(() -> node.replace(content(LivesPolicy.RECOVERY), NOW)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void la_regla_se_guarda_normalizada_y_se_relee_igual() {
		Rule.Group rule = new Rule.Group(Rule.Op.OR, 10L, List.of(new Rule.NodeLeaf(UUID.randomUUID())));
		Node node = new Node(roadmap, NodeType.CONTENT, null, new Node.Content(section, "Lectura", null, null,
				LivesPolicy.STANDARD, 0, null, rule), NOW);

		assertThat(node.rule()).isEqualTo(rule);
	}

	@Test
	void el_credito_de_xp_va_de_1_a_un_millon() {
		UUID cohort = UUID.randomUUID();
		UUID student = UUID.randomUUID();
		assertThat(new XpCredit(cohort, student, XpSource.MARKET_CHEST, UUID.randomUUID(), 1, NOW).xp()).isEqualTo(1);
		assertThat(new XpCredit(cohort, student, XpSource.MARKET_CHEST, UUID.randomUUID(), 1_000_000, NOW).xp())
				.isEqualTo(1_000_000);
		assertThatThrownBy(() -> new XpCredit(cohort, student, XpSource.MARKET_CHEST, UUID.randomUUID(), 0, NOW))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new XpCredit(cohort, student, XpSource.MARKET_CHEST, UUID.randomUUID(), 1_000_001, NOW))
				.isInstanceOf(IllegalArgumentException.class);
	}

	private Node.Content content(LivesPolicy policy) {
		return new Node.Content(section, "Nodo", null, null, policy, 0, null, null);
	}
}
