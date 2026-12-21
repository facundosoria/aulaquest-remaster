package com.aulaquest.roadmap.application;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.aulaquest.challenges.spi.ChallengeKind;
import com.aulaquest.challenges.spi.ChallengeStatus;
import com.aulaquest.challenges.spi.ChallengeSummary;
import com.aulaquest.roadmap.application.ProgressEvaluator.Inputs;
import com.aulaquest.roadmap.application.ProgressEvaluator.NodeShape;
import com.aulaquest.roadmap.application.ProgressEvaluator.Progress;
import com.aulaquest.roadmap.application.ProgressEvaluator.SectionShape;
import com.aulaquest.roadmap.domain.LivesPolicy;
import com.aulaquest.roadmap.domain.rules.NodeState;
import com.aulaquest.roadmap.domain.rules.Rule;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** {@link ProgressEvaluator} con la hora fija (criterios 11 a 14 y 17; la precedencia de los estados del 9). */
class ProgressEvaluatorTest {

	private static final Instant AHORA = Instant.parse("2026-12-21T12:00:00Z");

	private final List<SectionShape> secciones = new ArrayList<>();
	private final List<NodeShape> nodos = new ArrayList<>();
	private final Map<UUID, ChallengeSummary> desafios = new HashMap<>();

	/** Criterio 11. */
	@Test
	void un_or_de_dos_nodos_se_cumple_con_uno_aprobado() {
		UUID s = seccion(null, null);
		UUID a = desafio(s, true, null);
		UUID b = desafio(s, true, null);
		UUID c = desafio(s, true, grupo(Rule.Op.OR, null, hoja(a), hoja(b)));

		Progress progreso = evaluar(Set.of(desafioDe(a)), 0, AHORA);

		assertThat(progreso.nodes().get(c).state()).isEqualTo(NodeState.AVAILABLE);
		assertThat(progreso.nodes().get(c).denial()).isNull();
	}

	/** Criterio 12: la XP de las reglas es la de desafíos que recibe el evaluador. */
	@Test
	void con_199_de_xp_falta_1_y_con_200_se_abre() {
		UUID s = seccion(null, null);
		UUID n = desafio(s, true, grupo(Rule.Op.AND, 200L));

		var bloqueado = evaluar(Set.of(), 199, AHORA).nodes().get(n);
		assertThat(bloqueado.state()).isEqualTo(NodeState.LOCKED);
		assertThat(bloqueado.missing().xp()).isEqualTo(1);
		assertThat(bloqueado.missing().reason()).isEqualTo("RULE_NOT_MET");
		assertThat(bloqueado.denial()).isEqualTo("RULE_NOT_MET");
		assertThat(evaluar(Set.of(), 200, AHORA).nodes().get(n).state()).isEqualTo(NodeState.AVAILABLE);
	}

	/** Criterio 13: completa con el obligatorio aprobado; el optativo y el de recuperación no cuentan. */
	@Test
	void la_seccion_se_completa_con_los_obligatorios_y_abre_la_que_la_pide() {
		UUID s1 = seccion(null, null);
		UUID obligatorio = desafio(s1, true, null);
		desafio(s1, false, null);
		UUID recuperacion = nodo(s1, UUID.randomUUID(), LivesPolicy.RECOVERY, null, null);
		desafios.put(desafioDe(recuperacion), resumen(desafioDe(recuperacion), ChallengeStatus.PUBLISHED, true, null));
		UUID s2 = seccion(null, grupo(Rule.Op.AND, null, new Rule.SectionLeaf(s1)));
		UUID enS2 = desafio(s2, true, null);
		UUID vacia = seccion(null, null);

		Progress antes = evaluar(Set.of(), 0, AHORA);
		assertThat(antes.sections().get(s1).complete()).isFalse();
		assertThat(antes.sections().get(s2).state()).isEqualTo(NodeState.Section.LOCKED);
		assertThat(antes.sections().get(s2).missing().sections()).containsExactly(s1);
		assertThat(antes.nodes().get(enS2).missing().sections()).containsExactly(s1);
		assertThat(antes.sections().get(vacia).complete()).isTrue();

		Progress despues = evaluar(Set.of(desafioDe(obligatorio)), 0, AHORA);
		assertThat(despues.sections().get(s1).complete()).isTrue();
		assertThat(despues.sections().get(s2).state()).isEqualTo(NodeState.Section.OPEN);
		assertThat(despues.nodes().get(enS2).state()).isEqualTo(NodeState.AVAILABLE);
	}

	/** Criterio 14, con la hora fija: antes de la apertura no; en el instante de la apertura, sí. */
	@Test
	void en_el_instante_de_la_apertura_se_abre() {
		Instant apertura = AHORA.plus(1, ChronoUnit.HOURS);
		UUID s = seccion(apertura, null);
		UUID enSeccion = desafio(s, true, null);
		UUID otra = seccion(null, null);
		UUID propio = nodo(otra, UUID.randomUUID(), LivesPolicy.STANDARD, apertura, null);
		desafios.put(desafioDe(propio), resumen(desafioDe(propio), ChallengeStatus.PUBLISHED, true, null));

		Progress antes = evaluar(Set.of(), 0, apertura.minusNanos(1000));
		assertThat(antes.nodes().get(enSeccion).denial()).isEqualTo("NOT_YET_OPEN");
		assertThat(antes.nodes().get(propio).denial()).isEqualTo("NOT_YET_OPEN");
		assertThat(antes.nodes().get(propio).state()).isEqualTo(NodeState.NOT_YET_OPEN);
		assertThat(antes.sections().get(s).state()).isEqualTo(NodeState.Section.NOT_YET_OPEN);

		Progress justo = evaluar(Set.of(), 0, apertura);
		assertThat(justo.nodes().get(enSeccion).denial()).isNull();
		assertThat(justo.nodes().get(propio).denial()).isNull();
		assertThat(justo.nodes().get(propio).state()).isEqualTo(NodeState.AVAILABLE);
	}

	/** Criterio 17: un desafío archivado sin aprobar no traba la sección y su hoja se da por cumplida. */
	@Test
	void un_desafio_archivado_sin_aprobar_no_traba() {
		UUID s = seccion(null, null);
		UUID archivado = desafio(s, true, null);
		desafios.put(desafioDe(archivado), resumen(desafioDe(archivado), ChallengeStatus.ARCHIVED, true, null));
		UUID otra = seccion(null, null);
		UUID pide = desafio(otra, true, grupo(Rule.Op.AND, null, hoja(archivado), new Rule.SectionLeaf(s)));

		Progress progreso = evaluar(Set.of(), 0, AHORA);

		assertThat(progreso.sections().get(s).complete()).isTrue();
		assertThat(progreso.nodes().get(archivado).state()).isEqualTo(NodeState.UNAVAILABLE);
		assertThat(progreso.nodes().get(pide).state()).isEqualTo(NodeState.AVAILABLE);
	}

	/** La precedencia del criterio 9: aprobado antes que vencido, vencido antes que cerrado por la regla. */
	@Test
	void los_estados_siguen_su_precedencia() {
		UUID s = seccion(null, null);
		UUID requisito = desafio(s, true, null);
		Rule.Group regla = grupo(Rule.Op.AND, null, hoja(requisito));
		UUID vencido = desafio(s, true, regla);
		desafios.put(desafioDe(vencido), resumen(desafioDe(vencido), ChallengeStatus.PUBLISHED, true, AHORA));
		UUID aprobadoYVencido = desafio(s, true, regla);
		desafios.put(desafioDe(aprobadoYVencido),
				resumen(desafioDe(aprobadoYVencido), ChallengeStatus.PUBLISHED, true, AHORA.minusSeconds(60)));
		UUID borrador = desafio(s, true, regla);
		desafios.put(desafioDe(borrador), resumen(desafioDe(borrador), ChallengeStatus.DRAFT, true, null));
		UUID contenido = nodo(s, null, LivesPolicy.STANDARD, null, regla);

		Progress progreso = evaluar(Set.of(desafioDe(aprobadoYVencido)), 0, AHORA);

		assertThat(progreso.nodes().get(aprobadoYVencido).state()).isEqualTo(NodeState.PASSED);
		assertThat(progreso.nodes().get(vencido).state()).isEqualTo(NodeState.CLOSED);
		assertThat(progreso.nodes().get(borrador).state()).isEqualTo(NodeState.UNAVAILABLE);
		assertThat(progreso.nodes().get(contenido).state()).isEqualTo(NodeState.LOCKED);
		assertThat(progreso.nodes().get(contenido).missing().nodes()).containsExactly(requisito);
		assertThat(progreso.nodes().get(requisito).missing()).isNull();
	}

	/**
	 * Criterio 21, en el evaluador: un nodo de recuperación se abre solo con cero vidas (sin cuenta, cuenta como que
	 * tiene), la regla se mira antes que las vidas y aprobarlo no lo deja {@code PASSED}.
	 */
	@Test
	void la_recuperacion_se_abre_solo_con_cero_vidas() {
		UUID s = seccion(null, null);
		UUID requisito = desafio(s, true, null);
		UUID desafio = UUID.randomUUID();
		desafios.put(desafio, resumen(desafio, ChallengeStatus.PUBLISHED, true, null));
		UUID recuperacion = nodo(s, desafio, LivesPolicy.RECOVERY, null, grupo(Rule.Op.AND, null, hoja(requisito)));

		var sinRegla = evaluarConVidas(Set.of(), 0).nodes().get(recuperacion);
		assertThat(sinRegla.denial()).isEqualTo("RULE_NOT_MET");
		assertThat(sinRegla.missing().reason()).isEqualTo("RULE_NOT_MET");
		for (Integer vidas : new Integer[] {1, null}) {
			var conVidas = evaluarConVidas(Set.of(desafioDe(requisito)), vidas).nodes().get(recuperacion);
			assertThat(conVidas.state()).isEqualTo(NodeState.LOCKED);
			assertThat(conVidas.denial()).isEqualTo("LIVES_AVAILABLE");
			assertThat(conVidas.missing()).isEqualTo(new ProgressEvaluator.Gap(List.of(), List.of(), 0, "LIVES_AVAILABLE"));
		}
		var sinVidas = evaluarConVidas(Set.of(desafioDe(requisito), desafio), 0).nodes().get(recuperacion);
		assertThat(sinVidas.state()).isEqualTo(NodeState.AVAILABLE);
		assertThat(sinVidas.denial()).isNull();
		assertThat(sinVidas.recovery()).isTrue();
		assertThat(evaluarConVidas(Set.of(desafioDe(requisito)), 0).nodes().get(requisito).recovery()).isFalse();
	}

	// --- Armado ---

	private Progress evaluarConVidas(Set<UUID> aprobados, Integer vidas) {
		return ProgressEvaluator.evaluate(new Inputs(secciones, nodos, desafios, aprobados, 0, vidas), AHORA);
	}

	private Progress evaluar(Set<UUID> aprobados, long xp, Instant ahora) {
		return ProgressEvaluator.evaluate(new Inputs(secciones, nodos, desafios, aprobados, xp), ahora);
	}

	private UUID seccion(Instant apertura, Rule.Group regla) {
		UUID id = UUID.randomUUID();
		secciones.add(new SectionShape(id, apertura, regla));
		return id;
	}

	/** Un nodo de desafío publicado, sin vencimiento. */
	private UUID desafio(UUID seccion, boolean obligatorio, Rule.Group regla) {
		UUID desafio = UUID.randomUUID();
		UUID id = nodo(seccion, desafio, LivesPolicy.STANDARD, null, regla);
		desafios.put(desafio, resumen(desafio, ChallengeStatus.PUBLISHED, obligatorio, null));
		return id;
	}

	private UUID nodo(UUID seccion, UUID desafio, LivesPolicy politica, Instant apertura, Rule.Group regla) {
		UUID id = UUID.randomUUID();
		nodos.add(new NodeShape(id, seccion, desafio, politica, apertura, regla));
		return id;
	}

	private UUID desafioDe(UUID nodo) {
		return nodos.stream().filter(n -> n.id().equals(nodo)).findFirst().orElseThrow().challengeId();
	}

	private static ChallengeSummary resumen(UUID id, ChallengeStatus estado, boolean obligatorio, Instant vence) {
		return new ChallengeSummary(id, UUID.randomUUID(), ChallengeKind.THEORETICAL, estado, "Desafío", obligatorio,
				vence);
	}

	private static Rule.Group grupo(Rule.Op op, Long minXp, Rule... operandos) {
		return new Rule.Group(op, minXp, List.of(operandos));
	}

	private static Rule.NodeLeaf hoja(UUID nodo) {
		return new Rule.NodeLeaf(nodo);
	}
}
