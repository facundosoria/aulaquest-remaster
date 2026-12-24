package com.aulaquest.practical.domain.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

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
	private static final Instant EL_23 = Instant.parse("2026-12-23T00:00:00Z");
	private static final Instant EL_24 = Instant.parse("2026-12-24T00:00:00Z");
	private static final Instant LA_UNA = Instant.parse("2026-12-23T01:00:00Z");
	private static final Map<String, Integer> SUYAS = Map.of("a", 10, "b", 5);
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
		Passed deAyer = aprobada(A, Instant.parse("2026-12-22T23:50:00Z"), 10, 5);
		assertThat(CountCheck.decide(trasLaMedianoche, true, PLAN, List.of(deAyer), null))
				.isEqualTo(new Decision.WaitControl());
	}

	/** Criterio 27: cambió con la fecha, o varió el mismo día. */
	@Test
	void el_cambio_de_un_dia_a_otro_no_es_inestable_y_el_del_mismo_dia_si() {
		Passed ayer = aprobada(A, Instant.parse("2026-12-22T15:00:00Z"), 10, 5);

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
					A, ENTREGA, fin(ENTREGA));
			assertThat(decidir(run, List.of(), null)).isEqualTo(sinComparar);
		}
		assertThat(decidir(corrida(List.of(suite("a", "0", 1), suite("b", "0", 1)), A, ENTREGA), List.of(), null))
				.isEqualTo(sinComparar);
	}

	/** Criterios 39 y 46: otra imagen u otro día, la entrega se corre de nuevo; sin trabajos, sin nota. */
	@Test
	void si_el_control_salio_con_otra_imagen_u_otro_dia_se_corre_de_nuevo_la_entrega() {
		for (Passed otro : List.of(aprobada(B, "02:05", 10, 5),
				aprobada(A, Instant.parse("2026-12-24T00:01:00Z"), 10, 5))) {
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
		Passed ayer = aprobada(A, Instant.parse("2026-12-22T23:50:00Z"), 10, 5);
		Passed control = aprobada(A, "00:40", 11, 5);

		assertThat(CountCheck.decide(run, true, PLAN, List.of(ayer), new Waited.Approved(control)))
				.isEqualTo(new Decision.UsualGrade(cantidades(11, 5)));
		// Una suite de cada una no vale: tiene que ser una entera.
		Passed otroControl = aprobada(A, "00:40", 10, 6);
		Passed otroAyer = aprobada(A, Instant.parse("2026-12-22T23:50:00Z"), 11, 5);
		assertThat(CountCheck.decide(corrida(entrega(11, 6), A, run.startedAt()), true, PLAN,
				List.of(otroAyer, otroControl), null)).isEqualTo(new Decision.Zero(Set.of("a"), cantidades(10, 6)));
	}

	/** Criterio 41 y filas 0 y 2: la máquina, o el corredor muerto, nunca es un 0. */
	@Test
	void la_falla_de_la_maquina_se_reintenta_y_al_final_deja_sin_nota() {
		Run muerto = new Run(JobStatus.DONE, Outcome.REJECTED, CountCheck.KILLED_AFTER_START, List.of(), A, ENTREGA,
				fin(ENTREGA));
		Run maquina = new Run(JobStatus.INFRA_FAILED, null, null, null, null, ENTREGA, fin(ENTREGA));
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

	// La medianoche UTC (criterio 48)

	private static final Instant CASI_MEDIANOCHE = Instant.parse("2026-12-22T23:59:50Z");

	/** El caso ejecutado por la revisión: control 23:30 con 10, entrega de las 23:59:50 que corre 11 ya en el día 23. */
	@Test
	void una_entrega_que_cruza_la_medianoche_no_queda_en_cero_y_se_corre_de_nuevo() {
		Run cruza = corrida(entrega(11, 5), A, CASI_MEDIANOCHE);
		Passed control = aprobada(A, Instant.parse("2026-12-22T23:30:00Z"), 10, 5);

		assertThat(CountCheck.decide(cruza, true, PLAN, List.of(control), null)).isEqualTo(new Decision.RunAgain());
		// Tampoco con un control que esperó y no sirvió, ni con uno posterior.
		for (Waited esperada : new Waited[] {new Waited.NotPassed(), new Waited.Failed(),
				new Waited.Approved(aprobada(A, "00:10", 10, 5))}) {
			assertThat(CountCheck.decide(cruza, true, PLAN, List.of(control), esperada)).isEqualTo(new Decision.RunAgain());
		}
		// Coincidir alcanza: el puntaje no necesita confirmación.
		assertThat(CountCheck.decide(corrida(entrega(10, 5), A, CASI_MEDIANOCHE), true, PLAN, List.of(control), null))
				.isEqualTo(new Decision.UsualGrade(cantidades(10, 5)));
	}

	/** Fila 3: la que cruza no tiene recientes, ni las del día en que empezó; solo la más cercana. */
	@Test
	void una_entrega_que_cruza_no_coincide_con_una_reciente_que_no_es_la_mas_cercana() {
		Run cruza = corrida(entrega(11, 5), A, CASI_MEDIANOCHE);
		Passed reciente = aprobada(A, Instant.parse("2026-12-22T23:30:00Z"), 11, 5);
		Passed cercana = aprobada(A, "00:01", 10, 5);

		assertThat(CountCheck.decide(cruza, true, PLAN, List.of(reciente, cercana), null))
				.isEqualTo(new Decision.RunAgain());
	}

	@Test
	void si_cruza_todas_las_veces_la_mira_el_docente() {
		Run cruza = corrida(entrega(11, 5), A, CASI_MEDIANOCHE);
		Passed controlQueCruza = aprobada(A, CASI_MEDIANOCHE, 10, 5);

		// Cruza la entrega y también el control: se repite mientras queden trabajos, y nunca se pide otro control.
		assertThat(CountCheck.decide(cruza, true, PLAN, List.of(controlQueCruza), new Waited.Approved(controlQueCruza)))
				.isEqualTo(new Decision.RunAgain());
		assertThat(CountCheck.decide(cruza, false, PLAN, List.of(controlQueCruza), null))
				.isEqualTo(new Decision.Fail(FailReason.DAY_CHANGED_WHILE_RUNNING));
	}

	/** El otro caso de la revisión: entrega de las 23:58 con 10, control tomado 23:59:50 que corre 11 ya en el día 23. */
	@Test
	void un_control_que_cruza_la_medianoche_no_se_compara_y_se_pide_otro() {
		Run entrega = corrida(entrega(10, 5), A, Instant.parse("2026-12-22T23:58:00Z"));
		Passed cruza = aprobada(A, CASI_MEDIANOCHE, 11, 5);

		assertThat(CountCheck.decide(entrega, true, PLAN, List.of(cruza), new Waited.Approved(cruza)))
				.isEqualTo(new Decision.WaitControl());
		// Ni para sacar, ni para dar la nota por coincidir, ni para decir que la cantidad es inestable.
		assertThat(decidir(entrega(11, 5), List.of(aprobada(A, Instant.parse("2026-12-23T23:59:50Z"), 11, 5)), null))
				.isEqualTo(new Decision.WaitControl());
		assertThat(decidir(entrega(12, 5), List.of(aprobada(A, "01:30", 10, 5),
				aprobada(A, Instant.parse("2026-12-23T23:59:50Z"), 11, 5)), null))
				.isEqualTo(new Decision.Zero(Set.of("a"), cantidades(10, 5)));
	}

	/** "O después de la entrega": con la cola cargada el control puede empezar mucho más de 60 minutos después. */
	@Test
	void un_control_que_empieza_90_minutos_despues_de_la_entrega_sirve() {
		Passed tarde = aprobada(A, "03:30", 10, 5);

		assertThat(decidir(entrega(11, 5), List.of(), new Waited.Approved(tarde)))
				.isEqualTo(new Decision.Zero(Set.of("a"), cantidades(10, 5)));
	}

	@Test
	void con_dos_a_la_misma_distancia_la_cantidad_esperada_no_depende_del_orden() {
		Passed antes = aprobada(A, "01:30", 10, 6);
		Passed despues = aprobada(A, "02:30", 10, 7);
		List<SuiteResult> sinB = List.of(suite("a", "1", 11), suite("b", "0", 5));

		assertThat(decidir(sinB, List.of(antes, despues), null))
				.isEqualTo(decidir(sinB, List.of(despues, antes), null))
				.isEqualTo(new Decision.Zero(Set.of("a"), cantidades(10, 7)));
		Passed mismaHora = aprobada(A, "02:30", 10, 8);
		assertThat(decidir(sinB, List.of(mismaHora, despues), null)).isEqualTo(decidir(sinB, List.of(despues, mismaHora), null));
	}

	@Test
	void una_suite_repetida_o_sin_maximo_no_suma() {
		Decision sinComparar = new Decision.UsualGrade(Map.of());

		assertThat(decidir(List.of(suite("a", "1", 1), suite("a", "1", 1), suite("b", "1", 5)), List.of(), null))
				.isEqualTo(sinComparar);
		assertThat(decidir(List.of(new SuiteResult("a", BigDecimal.ONE, BigDecimal.ZERO, 1, 1)), List.of(), null))
				.isEqualTo(sinComparar);
	}

	// Todas las combinaciones

	private enum Trabajo {
		MAQUINA, MUERTO, CORTADO, NO_SUMA, SIN_IMAGEN, COMPARABLE
	}

	/**
	 * Cada combinación cumple la condición de <b>una sola</b> fila de la tabla, escrita acá sin depender del orden, y
	 * la decisión es la de esa fila. Ningún 0 sale sin una prueba reciente que difiera en esa suite, ni si la entrega
	 * cruzó la medianoche; y todo lo que vuelve a correr gasta un trabajo, así que termina.
	 */
	@Test
	void todas_las_combinaciones_tienen_una_sola_fila_terminan_y_no_hay_cero_sin_prueba_reciente() {
		List<Passed> posibles = new ArrayList<>();
		// De ayer, del día (vieja, antes, después, 90 minutos después), y las que cruzan la medianoche de cada lado.
		for (Instant hora : List.of(Instant.parse("2026-12-22T23:50:00Z"), hora("00:30"), hora("01:30"), hora("02:30"),
				hora("03:30"), CASI_MEDIANOCHE, Instant.parse("2026-12-23T23:59:50Z"))) {
			for (String imagen : List.of(A, B)) {
				// Las de la otra imagen solo tienen que quedar afuera: con una cantidad alcanza.
				for (int[] n : imagen.equals(A) ? new int[][] {{10, 5}, {11, 5}, {10, 6}, {11, 6}} : new int[][] {{11, 6}}) {
					posibles.add(aprobada(imagen, hora, n[0], n[1]));
				}
			}
		}
		// Hasta dos en la lista, más la que esperó.
		List<List<Passed>> conjuntos = new ArrayList<>();
		conjuntos.add(List.of());
		for (int i = 0; i < posibles.size(); i++) {
			conjuntos.add(List.of(posibles.get(i)));
			for (int j = i + 1; j < posibles.size(); j++) {
				conjuntos.add(List.of(posibles.get(i), posibles.get(j)));
			}
		}
		List<Waited> esperadas = new ArrayList<>();
		esperadas.add(null);
		esperadas.add(new Waited.NotPassed());
		esperadas.add(new Waited.Failed());
		posibles.forEach(p -> esperadas.add(new Waited.Approved(p)));
		Set<String> filasVistas = new HashSet<>();

		for (Trabajo trabajo : Trabajo.values()) {
			for (boolean cruza : new boolean[] {false, true}) {
				Run sinCruzar = trabajo(trabajo);
				Run run = !cruza ? sinCruzar
						: new Run(sinCruzar.status(), sinCruzar.outcome(), sinCruzar.reason(), sinCruzar.suites(),
								sinCruzar.image(), ENTREGA, Instant.parse("2026-12-24T00:00:10Z"));
				// Las filas 0 a 2 no miran las pruebas: con pocas alcanza.
				List<List<Passed>> aProbar = trabajo == Trabajo.COMPARABLE ? conjuntos : conjuntos.subList(0, 40);
				for (List<Passed> aprobadas : aProbar) {
					for (Waited esperada : esperadas) {
						for (boolean quedan : new boolean[] {true, false}) {
							filasVistas.add(revisar(trabajo, run, cruza, quedan, aprobadas, esperada));
						}
					}
				}
			}
		}
		assertThat(filasVistas).containsExactlyInAnyOrder("0", "1", "2", "3", "3b", "4", "5", "6", "7", "8");
	}

	private static final List<String> FILAS = List.of("0", "1", "2", "3", "3b", "4", "5", "6", "7", "8");

	/** Devuelve la fila que valió. El mensaje de cada caso se arma solo si falla: son cientos de miles. */
	private static String revisar(Trabajo trabajo, Run run, boolean cruza, boolean quedan, List<Passed> aprobadas,
			Waited esperada) {
		List<Passed> misma = new ArrayList<>(2);
		Passed esperado = esperada instanceof Waited.Approved a ? a.run() : null;
		for (Passed p : aprobadas) {
			if (p.image().equals(A) && !cruzaDia(p)) {
				misma.add(p);
			}
		}
		if (esperado != null && esperado.image().equals(A) && !cruzaDia(esperado)) {
			misma.add(esperado);
		}
		// La entrega empezó el 23 a las 02:00: reciente es de ese día y desde la 01:00. Si cruzó, ninguna es de su día.
		List<Passed> delDia = cruza ? List.of() : misma.stream().filter(p -> esDel23(p.startedAt())).toList();
		List<Passed> recientes = delDia.stream().filter(p -> !p.startedAt().isBefore(LA_UNA)).toList();
		List<Passed> referencias = cercanas(recientes);
		boolean comparable = trabajo == Trabajo.COMPARABLE;
		boolean coincide = comparable && (cercanas(misma).stream().anyMatch(p -> p.counts().equals(SUYAS))
				|| referencias.stream().anyMatch(p -> p.counts().equals(SUYAS)));
		boolean cruzada = comparable && !coincide && cruza;
		boolean inestable = comparable && !coincide && !cruza && varia(referencias, delDia);
		boolean sigue = comparable && !coincide && !cruza && !inestable;
		boolean sinServir = esperada instanceof Waited.NotPassed || esperada instanceof Waited.Failed;
		boolean repetible = esperado != null && esperado.image().equals(A)
				&& (cruzaDia(esperado) || esDel23(esperado.startedAt()));

		boolean[] filas = {
				trabajo == Trabajo.MAQUINA || trabajo == Trabajo.MUERTO,
				trabajo == Trabajo.CORTADO || trabajo == Trabajo.NO_SUMA,
				trabajo == Trabajo.SIN_IMAGEN,
				coincide,
				cruzada,
				inestable,
				sigue && sinServir,
				sigue && !sinServir && !recientes.isEmpty(),
				sigue && !sinServir && recientes.isEmpty() && (esperada == null || repetible),
				sigue && !sinServir && recientes.isEmpty() && esperado != null && !repetible,
		};
		int valen = 0;
		String fila = null;
		for (int i = 0; i < filas.length; i++) {
			if (filas[i]) {
				valen++;
				fila = FILAS.get(i);
			}
		}

		Decision decision = CountCheck.decide(run, quedan, PLAN, aprobadas, esperada);
		boolean cumple = valen == 1 && switch (fila) {
			case "0" -> decision.equals(quedan ? new Decision.Retry() : new Decision.Fail(
					trabajo == Trabajo.MUERTO ? FailReason.KILLED_AFTER_START : FailReason.GRADER_FAILED));
			case "1", "3" -> decision instanceof Decision.UsualGrade;
			case "2" -> decision.equals(quedan ? new Decision.Retry() : new Decision.Fail(FailReason.GRADER_FAILED));
			case "3b" -> decision.equals(quedan ? new Decision.RunAgain()
					: new Decision.Fail(FailReason.DAY_CHANGED_WHILE_RUNNING));
			case "4" -> decision.equals(new Decision.Fail(FailReason.UNSTABLE_TEST_COUNT));
			case "5" -> decision.equals(new Decision.Fail(esperada instanceof Waited.NotPassed
					? FailReason.REFERENCE_NOT_PASSING : FailReason.REFERENCE_NOT_AVAILABLE));
			case "6" -> decision instanceof Decision.Zero;
			case "7" -> decision.equals(new Decision.WaitControl());
			default -> decision.equals(quedan ? new Decision.RunAgain()
					: new Decision.Fail(FailReason.REFERENCE_NOT_COMPARABLE));
		};
		// Lo que vuelve a correr la entrega gasta un trabajo, y sin trabajos no hay repetición.
		cumple &= quedan || !(decision instanceof Decision.Retry || decision instanceof Decision.RunAgain);
		if (decision instanceof Decision.Zero cero) {
			cumple &= !cruza && !cero.zeroed().isEmpty() && cero.zeroed().stream().allMatch(suite -> referencias.stream()
					.anyMatch(p -> !Objects.equals(p.counts().get(suite), SUYAS.get(suite))
							&& Objects.equals(p.counts().get(suite), cero.expected().get(suite))));
		}
		// El orden en que llegan las pruebas no cambia nada.
		if (aprobadas.size() == 2) {
			cumple &= CountCheck.decide(run, quedan, PLAN, aprobadas.reversed(), esperada).equals(decision);
		}
		if (!cumple) {
			fail("filas " + Arrays.toString(filas) + " cruza=" + cruza + " quedan=" + quedan + " " + trabajo + " "
					+ aprobadas + " " + esperada + ": " + decision);
		}
		return fila;
	}

	/** Alguna suite que difiere de una de las recientes más cercanas tiene más de una cantidad ese día. */
	private static boolean varia(List<Passed> referencias, List<Passed> delDia) {
		return SUYAS.keySet().stream()
				.anyMatch(suite -> referencias.stream()
						.anyMatch(p -> !Objects.equals(p.counts().get(suite), SUYAS.get(suite)))
						&& delDia.stream().map(p -> p.counts().get(suite)).distinct().count() > 1);
	}

	private static List<Passed> cercanas(List<Passed> pruebas) {
		long minimo = Long.MAX_VALUE;
		for (Passed p : pruebas) {
			minimo = Math.min(minimo, distancia(p));
		}
		long menor = minimo;
		return pruebas.stream().filter(p -> distancia(p) == menor).toList();
	}

	private static long distancia(Passed prueba) {
		return Math.abs(prueba.startedAt().getEpochSecond() - ENTREGA.getEpochSecond());
	}

	private static boolean esDel23(Instant hora) {
		return !hora.isBefore(EL_23) && hora.isBefore(EL_24);
	}

	private static boolean cruzaDia(Passed prueba) {
		return prueba.startedAt().equals(CASI_MEDIANOCHE) || prueba.startedAt().equals(Instant.parse("2026-12-23T23:59:50Z"));
	}

	private static Run trabajo(Trabajo trabajo) {
		return switch (trabajo) {
			case MAQUINA -> new Run(JobStatus.INFRA_FAILED, null, null, null, null, ENTREGA, fin(ENTREGA));
			case MUERTO -> new Run(JobStatus.DONE, Outcome.REJECTED, CountCheck.KILLED_AFTER_START, List.of(), A, ENTREGA,
					fin(ENTREGA));
			case CORTADO -> new Run(JobStatus.DONE, Outcome.TIMEOUT, null, entrega(10, 5), A, ENTREGA, fin(ENTREGA));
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

	/** Las corridas de estos casos duran 30 segundos. */
	private static Instant fin(Instant empezo) {
		return empezo.plusSeconds(30);
	}

	private static Run corrida(List<SuiteResult> suites, String imagen, Instant empezo) {
		return new Run(JobStatus.DONE, Outcome.COMPLETED, null, suites, imagen, empezo, fin(empezo));
	}

	private static List<SuiteResult> entrega(int a, int b) {
		return List.of(suite("a", "1", a), suite("b", "1", b));
	}

	private static SuiteResult suite(String id, String ganados, int corridas) {
		return new SuiteResult(id, new BigDecimal(ganados), BigDecimal.ONE, corridas, corridas);
	}

	private static Passed aprobada(String imagen, String hora, int a, int b) {
		return aprobada(imagen, hora(hora), a, b);
	}

	private static Passed aprobada(String imagen, Instant empezo, int a, int b) {
		return new Passed(imagen, empezo, fin(empezo), cantidades(a, b));
	}

	private static Instant hora(String hora) {
		return Instant.parse("2026-12-23T" + hora + ":00Z");
	}

	private static Map<String, Integer> cantidades(int a, int b) {
		return Map.of("a", a, "b", b);
	}
}
