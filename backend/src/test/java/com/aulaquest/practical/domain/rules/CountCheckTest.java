package com.aulaquest.practical.domain.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.IntStream;

import com.aulaquest.grading.spi.JobStatus;
import com.aulaquest.grading.spi.Outcome;
import com.aulaquest.grading.spi.SuiteResult;
import com.aulaquest.practical.domain.rules.CountCheck.Decision;
import com.aulaquest.practical.domain.rules.CountCheck.FailReason;
import com.aulaquest.practical.domain.rules.CountCheck.Passed;
import com.aulaquest.practical.domain.rules.CountCheck.Run;
import com.aulaquest.practical.domain.rules.CountCheck.Waited;
import org.junit.jupiter.api.Test;

/** La tabla de decisión de {@code grading-confianza/plan.md}: sus criterios y todas las combinaciones. */
class CountCheckTest {

	private static final String A = "sha256:" + "a".repeat(64);
	private static final String B = "sha256:" + "b".repeat(64);
	/** La entrega: sus dos suites corrieron 10 y 5 pruebas y suman. */
	private static final Instant ENTREGA = Instant.parse("2026-12-23T02:00:00Z");
	private static final List<PlanSuite> PLAN = List.of(new PlanSuite("a", List.of("ATest"), 30, 40),
			new PlanSuite("b", List.of("BTest"), 30, 60));

	// Criterios, con nombre y números

	@Test
	void con_las_cantidades_esperadas_la_nota_es_la_de_siempre() {
		assertThat(decidir(entrega(10, 5), List.of(aprobada(A, "01:30", 10, 5)), null))
				.isEqualTo(new Decision.UsualGrade(cantidades(10, 5)));
	}

	/** Criterio 25: 1 de 1 donde se esperaban 10, y 11 de 11: "distinta" es más o menos. */
	@Test
	void otra_cantidad_confirmada_pone_en_cero_esa_suite() {
		for (int corridas : new int[] {1, 11}) {
			assertThat(decidir(entrega(corridas, 5), List.of(aprobada(A, "01:30", 10, 5)), null))
					.isEqualTo(new Decision.Zero(Set.of("a"), cantidades(10, 5)));
		}
	}

	/** Criterio 26: a 61 minutos, o de ayer a las 23:50 con la entrega a las 00:05, no alcanza para el 0. */
	@Test
	void sin_prueba_reciente_se_espera_un_control() {
		assertThat(decidir(entrega(1, 5), List.of(aprobada(A, "00:59", 10, 5)), null))
				.isEqualTo(new Decision.WaitControl());
		assertThat(decidir(entrega(1, 5), List.of(aprobada(A, "01:00", 10, 5)), null))
				.isEqualTo(new Decision.Zero(Set.of("a"), cantidades(10, 5)));
		Run trasLaMedianoche = corrida(entrega(1, 5), A, Instant.parse("2026-12-23T00:05:00Z"));
		Passed deAyer = new Passed(A, Instant.parse("2026-12-22T23:50:00Z"), cantidades(10, 5));
		assertThat(CountCheck.decide(trasLaMedianoche, true, PLAN, List.of(deAyer), null))
				.isEqualTo(new Decision.WaitControl());
	}

	/** Criterio 27: cambió con la fecha, o varió el mismo día. */
	@Test
	void el_cambio_de_un_dia_a_otro_no_es_inestable_y_el_del_mismo_dia_si() {
		Passed ayer = new Passed(A, Instant.parse("2026-12-22T15:00:00Z"), cantidades(10, 5));

		assertThat(decidir(entrega(11, 5), List.of(ayer, aprobada(A, "02:30", 11, 5)), null))
				.isEqualTo(new Decision.UsualGrade(cantidades(11, 5)));
		assertThat(decidir(entrega(12, 5), List.of(ayer, aprobada(A, "02:30", 11, 5)), null))
				.isEqualTo(new Decision.Zero(Set.of("a"), cantidades(11, 5)));
		assertThat(decidir(entrega(12, 5), List.of(aprobada(A, "00:30", 10, 5), aprobada(A, "01:30", 11, 5)), null))
				.isEqualTo(new Decision.Fail(FailReason.UNSTABLE_TEST_COUNT));
	}

	/** Criterios 28 y 29: la imagen sin prueba espera; el control que no sirve deja sin nota, nunca con 0. */
	@Test
	void una_imagen_sin_prueba_espera_y_un_control_que_no_sirve_deja_sin_nota() {
		assertThat(decidir(entrega(1, 5), List.of(aprobada(B, "01:30", 10, 5)), null))
				.isEqualTo(new Decision.WaitControl());
		assertThat(decidir(entrega(1, 5), List.of(), new Waited.NotPassed()))
				.isEqualTo(new Decision.Fail(FailReason.REFERENCE_NOT_PASSING));
		assertThat(decidir(entrega(1, 5), List.of(), new Waited.Failed()))
				.isEqualTo(new Decision.Fail(FailReason.REFERENCE_NOT_AVAILABLE));
	}

	/** Criterio 32: en 0, cortada o rechazada no se compara. */
	@Test
	void lo_que_no_suma_no_se_compara() {
		Decision sinComparar = new Decision.UsualGrade(Map.of());
		for (Outcome corte : new Outcome[] {Outcome.TIMEOUT, Outcome.MEMORY_LIMIT, Outcome.REJECTED}) {
			Run run = new Run(JobStatus.DONE, corte, corte == Outcome.REJECTED ? "SOURCE_TOO_LARGE" : null, entrega(1, 1),
					A, ENTREGA);
			assertThat(decidir(run, List.of(), null)).isEqualTo(sinComparar);
		}
		assertThat(decidir(corrida(List.of(suite("a", "0", 1), suite("b", "0", 1)), A, ENTREGA), List.of(), null))
				.isEqualTo(sinComparar);
	}

	/** Criterios 39 y 46: otra imagen u otro día, la entrega se corre de nuevo; sin trabajos, sin nota. */
	@Test
	void si_el_control_salio_con_otra_imagen_u_otro_dia_se_corre_de_nuevo_la_entrega() {
		for (Passed otro : List.of(aprobada(B, "02:05", 10, 5),
				new Passed(A, Instant.parse("2026-12-24T00:01:00Z"), cantidades(10, 5)))) {
			Waited esperada = new Waited.Approved(otro);
			// El de mañana es posterior pero de otro día: no es reciente, y la entrega no coincide.
			assertThat(CountCheck.decide(corrida(entrega(1, 5), A, ENTREGA), true, PLAN, List.of(), esperada))
					.isEqualTo(new Decision.RunAgain());
			assertThat(CountCheck.decide(corrida(entrega(1, 5), A, ENTREGA), false, PLAN, List.of(), esperada))
					.isEqualTo(new Decision.Fail(FailReason.REFERENCE_NOT_COMPARABLE));
		}
	}

	/** Criterio 47: el control esperado es de la misma imagen y día pero quedó viejo: otro control, sin gastar trabajo. */
	@Test
	void si_el_control_esperado_quedo_viejo_se_espera_otro() {
		Waited viejo = new Waited.Approved(aprobada(A, "00:30", 10, 5));

		assertThat(decidir(entrega(11, 5), List.of(), viejo)).isEqualTo(new Decision.WaitControl());
		assertThat(CountCheck.decide(corrida(entrega(11, 5), A, ENTREGA), false, PLAN, List.of(), viejo))
				.isEqualTo(new Decision.WaitControl());
	}

	/** Criterio 46: la más cercana es de ayer y el control de hoy, que coincide, está más lejos. */
	@Test
	void coincidir_con_la_reciente_alcanza_aunque_haya_una_mas_cercana() {
		Run run = corrida(entrega(11, 5), A, Instant.parse("2026-12-23T00:05:00Z"));
		Passed ayer = new Passed(A, Instant.parse("2026-12-22T23:50:00Z"), cantidades(10, 5));
		Passed control = aprobada(A, "00:40", 11, 5);

		assertThat(CountCheck.decide(run, true, PLAN, List.of(ayer), new Waited.Approved(control)))
				.isEqualTo(new Decision.UsualGrade(cantidades(11, 5)));
		// Una suite de cada una no vale: tiene que ser una entera.
		Passed otroControl = aprobada(A, "00:40", 10, 6);
		Passed otroAyer = new Passed(A, Instant.parse("2026-12-22T23:50:00Z"), cantidades(11, 5));
		assertThat(CountCheck.decide(corrida(entrega(11, 6), A, run.startedAt()), true, PLAN,
				List.of(otroAyer, otroControl), null)).isEqualTo(new Decision.Zero(Set.of("a"), cantidades(10, 6)));
	}

	/** Criterio 41 y filas 0 y 2: la máquina, o el corredor muerto, nunca es un 0. */
	@Test
	void la_falla_de_la_maquina_se_reintenta_y_al_final_deja_sin_nota() {
		Run muerto = new Run(JobStatus.DONE, Outcome.REJECTED, CountCheck.KILLED_AFTER_START, List.of(), A, ENTREGA);
		Run maquina = new Run(JobStatus.INFRA_FAILED, null, null, null, null, ENTREGA);
		Run sinImagen = corrida(entrega(10, 5), null, ENTREGA);

		for (Run run : List.of(muerto, maquina, sinImagen)) {
			assertThat(CountCheck.decide(run, true, PLAN, List.of(), null)).isEqualTo(new Decision.Retry());
		}
		assertThat(CountCheck.decide(muerto, false, PLAN, List.of(), null))
				.isEqualTo(new Decision.Fail(FailReason.KILLED_AFTER_START));
		for (Run run : List.of(maquina, sinImagen)) {
			assertThat(CountCheck.decide(run, false, PLAN, List.of(), null))
					.isEqualTo(new Decision.Fail(FailReason.GRADER_FAILED));
		}
	}

	// Todas las combinaciones

	private enum Trabajo {
		MAQUINA, MUERTO, CORTADO, NO_SUMA, SIN_IMAGEN, COMPARABLE
	}

	/**
	 * Cada combinación cumple la condición de <b>una sola</b> fila de la tabla, escrita acá sin depender del orden, y
	 * la decisión es la de esa fila. Y ningún 0 sale sin una prueba reciente que difiera en esa suite.
	 */
	@Test
	void todas_las_combinaciones_tienen_una_sola_fila_y_ningun_cero_sin_prueba_reciente() {
		List<Passed> posibles = new ArrayList<>();
		for (Instant hora : List.of(Instant.parse("2026-12-22T23:50:00Z"), hora("00:30"), hora("01:30"), hora("02:30"))) {
			for (String imagen : List.of(A, B)) {
				for (Map<String, Integer> cuantas : List.of(cantidades(10, 5), cantidades(11, 5), cantidades(10, 6),
						cantidades(11, 6))) {
					posibles.add(new Passed(imagen, hora, cuantas));
				}
			}
		}
		List<List<Passed>> conjuntos = new ArrayList<>();
		conjuntos.add(List.of());
		for (int i = 0; i < posibles.size(); i++) {
			conjuntos.add(List.of(posibles.get(i)));
			for (int j = i + 1; j < posibles.size(); j++) {
				conjuntos.add(List.of(posibles.get(i), posibles.get(j)));
				for (int k = j + 1; k < posibles.size(); k++) {
					conjuntos.add(List.of(posibles.get(i), posibles.get(j), posibles.get(k)));
				}
			}
		}
		List<Waited> esperadas = new ArrayList<>();
		esperadas.add(null);
		esperadas.add(new Waited.NotPassed());
		esperadas.add(new Waited.Failed());
		posibles.forEach(p -> esperadas.add(new Waited.Approved(p)));
		boolean[] filasVistas = new boolean[9];

		for (Trabajo trabajo : Trabajo.values()) {
			Run run = trabajo(trabajo);
			// Las filas 0 a 2 no miran las pruebas: con pocas alcanza.
			List<List<Passed>> aProbar = trabajo == Trabajo.COMPARABLE ? conjuntos : conjuntos.subList(0, 40);
			for (List<Passed> aprobadas : aProbar) {
				for (Waited esperada : esperadas) {
					for (boolean quedan : new boolean[] {true, false}) {
						filasVistas[revisar(trabajo, run, quedan, aprobadas, esperada)] = true;
					}
				}
			}
		}
		assertThat(filasVistas).containsOnly(true);
	}

	/** Devuelve la fila que valió. */
	private static int revisar(Trabajo trabajo, Run run, boolean quedan, List<Passed> aprobadas, Waited esperada) {
		List<Passed> todas = new ArrayList<>(aprobadas);
		if (esperada instanceof Waited.Approved a) {
			todas.add(a.run());
		}
		List<Passed> misma = todas.stream().filter(p -> p.image().equals(A)).toList();
		List<Passed> delDia = misma.stream().filter(p -> p.startedAt().toString().startsWith("2026-12-23")).toList();
		// La entrega empezó a las 02:00: reciente es del día y desde la 01:00.
		List<Passed> recientes = delDia.stream().filter(p -> !p.startedAt().isBefore(hora("01:00"))).toList();
		Map<String, Integer> suyas = cantidades(10, 5);
		boolean comparable = trabajo == Trabajo.COMPARABLE;
		boolean coincide = comparable && (cercanas(misma).stream().anyMatch(p -> p.counts().equals(suyas))
				|| cercanas(recientes).stream().anyMatch(p -> p.counts().equals(suyas)));
		boolean inestable = comparable && !coincide && varia(suyas, cercanas(recientes), delDia);
		boolean sigue = comparable && !coincide && !inestable;
		boolean sinServir = esperada instanceof Waited.NotPassed || esperada instanceof Waited.Failed;
		Passed esperado = esperada instanceof Waited.Approved a ? a.run() : null;
		boolean esperadaVieja = esperado != null && esperado.image().equals(A)
				&& esperado.startedAt().toString().startsWith("2026-12-23");

		boolean[] filas = {
				trabajo == Trabajo.MAQUINA || trabajo == Trabajo.MUERTO,
				trabajo == Trabajo.CORTADO || trabajo == Trabajo.NO_SUMA,
				trabajo == Trabajo.SIN_IMAGEN,
				coincide,
				inestable,
				sigue && sinServir,
				sigue && !sinServir && !recientes.isEmpty(),
				sigue && !sinServir && recientes.isEmpty() && (esperada == null || esperadaVieja),
				sigue && !sinServir && recientes.isEmpty() && esperado != null && !esperadaVieja,
		};
		String caso = trabajo + " quedan=" + quedan + " " + aprobadas + " " + esperada;
		List<Integer> valen = IntStream.range(0, filas.length).filter(i -> filas[i]).boxed().toList();
		assertThat(valen).as(caso).hasSize(1);

		Decision decision = CountCheck.decide(run, quedan, PLAN, aprobadas, esperada);
		int fila = valen.getFirst();
		boolean cumple = switch (fila) {
			case 0 -> decision.equals(quedan ? new Decision.Retry() : new Decision.Fail(
					trabajo == Trabajo.MUERTO ? FailReason.KILLED_AFTER_START : FailReason.GRADER_FAILED));
			case 1, 3 -> decision instanceof Decision.UsualGrade;
			case 2 -> decision.equals(quedan ? new Decision.Retry() : new Decision.Fail(FailReason.GRADER_FAILED));
			case 4 -> decision.equals(new Decision.Fail(FailReason.UNSTABLE_TEST_COUNT));
			case 5 -> decision.equals(new Decision.Fail(esperada instanceof Waited.NotPassed
					? FailReason.REFERENCE_NOT_PASSING : FailReason.REFERENCE_NOT_AVAILABLE));
			case 6 -> decision instanceof Decision.Zero;
			case 7 -> decision.equals(new Decision.WaitControl());
			default -> decision.equals(quedan ? new Decision.RunAgain()
					: new Decision.Fail(FailReason.REFERENCE_NOT_COMPARABLE));
		};
		assertThat(cumple).as("fila %s, %s: %s", fila, caso, decision).isTrue();
		if (decision instanceof Decision.Zero cero) {
			assertThat(cero.zeroed()).as(caso).isNotEmpty().allSatisfy(suite -> assertThat(cercanas(recientes))
					.anyMatch(p -> !Objects.equals(p.counts().get(suite), suyas.get(suite))
							&& Objects.equals(p.counts().get(suite), cero.expected().get(suite))));
			// El orden en que llegan las pruebas no cambia a quién se le saca.
			assertThat(CountCheck.decide(run, quedan, PLAN, aprobadas.reversed(), esperada)).as(caso).isEqualTo(decision);
		}
		return fila;
	}

	/** Alguna suite que difiere de una de las recientes más cercanas tiene más de una cantidad ese día. */
	private static boolean varia(Map<String, Integer> suyas, List<Passed> referencias, List<Passed> delDia) {
		return suyas.keySet().stream()
				.anyMatch(suite -> referencias.stream()
						.anyMatch(p -> !Objects.equals(p.counts().get(suite), suyas.get(suite)))
						&& delDia.stream().map(p -> p.counts().get(suite)).distinct().count() > 1);
	}

	private static List<Passed> cercanas(List<Passed> pruebas) {
		long minimo = pruebas.stream().mapToLong(CountCheckTest::distancia).min().orElse(0);
		return pruebas.stream().filter(p -> distancia(p) == minimo).toList();
	}

	private static long distancia(Passed prueba) {
		return Math.abs(prueba.startedAt().getEpochSecond() - ENTREGA.getEpochSecond());
	}

	private static Run trabajo(Trabajo trabajo) {
		return switch (trabajo) {
			case MAQUINA -> new Run(JobStatus.INFRA_FAILED, null, null, null, null, ENTREGA);
			case MUERTO -> new Run(JobStatus.DONE, Outcome.REJECTED, CountCheck.KILLED_AFTER_START, List.of(), A, ENTREGA);
			case CORTADO -> new Run(JobStatus.DONE, Outcome.TIMEOUT, null, entrega(10, 5), A, ENTREGA);
			case NO_SUMA -> corrida(List.of(suite("a", "0", 10), suite("b", "0", 5)), A, ENTREGA);
			case SIN_IMAGEN -> corrida(entrega(10, 5), null, ENTREGA);
			case COMPARABLE -> corrida(entrega(10, 5), A, ENTREGA);
		};
	}

	private static Decision decidir(List<SuiteResult> suites, List<Passed> aprobadas, Waited esperada) {
		return decidir(corrida(suites, A, ENTREGA), aprobadas, esperada);
	}

	private static Decision decidir(Run run, List<Passed> aprobadas, Waited esperada) {
		return CountCheck.decide(run, true, PLAN, aprobadas, esperada);
	}

	private static Run corrida(List<SuiteResult> suites, String imagen, Instant empezo) {
		return new Run(JobStatus.DONE, Outcome.COMPLETED, null, suites, imagen, empezo);
	}

	private static List<SuiteResult> entrega(int a, int b) {
		return List.of(suite("a", "1", a), suite("b", "1", b));
	}

	private static SuiteResult suite(String id, String ganados, int corridas) {
		return new SuiteResult(id, new BigDecimal(ganados), BigDecimal.ONE, corridas, corridas);
	}

	private static Passed aprobada(String imagen, String hora, int a, int b) {
		return new Passed(imagen, hora(hora), cantidades(a, b));
	}

	private static Instant hora(String hora) {
		return Instant.parse("2026-12-23T" + hora + ":00Z");
	}

	private static Map<String, Integer> cantidades(int a, int b) {
		return Map.of("a", a, "b", b);
	}
}
