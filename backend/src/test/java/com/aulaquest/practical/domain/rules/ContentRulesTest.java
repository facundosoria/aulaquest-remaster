package com.aulaquest.practical.domain.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import com.aulaquest.grading.spi.GradingProfile;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.practical.domain.rules.ContentRules.CheckedContent;
import com.aulaquest.practical.domain.rules.ContentRules.ContentInput;
import com.aulaquest.practical.domain.rules.ContentRules.SuiteInput;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** El contenido que arma el docente (criterio 7), en sus bordes. */
class ContentRulesTest {

	private static final String CUENTA = "Escuela-Demo";
	private static final String PERFIL = "java21-junit";
	private static final List<SuiteInput> UNA = List.of(suite("basicos"));

	@Test
	void un_contenido_completo_queda_revisado_con_la_cuenta_como_la_tiene_la_conexion() {
		CheckedContent revisado = ContentRules.check(
				new ContentInput("escuela-demo/tp1", PERFIL, null, null, UNA), CUENTA);

		assertThat(revisado.templateOwner()).isEqualTo(CUENTA);
		assertThat(revisado.templateName()).isEqualTo("tp1");
		assertThat(revisado.profile()).isEqualTo(GradingProfile.JAVA21_JUNIT);
		assertThat(revisado.timeoutSeconds()).isNull();
		assertThat(revisado.memoryMb()).isNull();
		assertThat(revisado.suites()).containsExactly(new PlanSuite("basicos", List.of("CalculadoraTest"), 30, 10));
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"", "tp1", "otra-cuenta/tp1", "Escuela-Demo/", "/tp1", "Escuela-Demo/a/b",
			"Escuela-Demo/..", "Escuela-Demo/con espacio", "https://github.com/Escuela-Demo/tp1"})
	void el_repositorio_plantilla_es_cuenta_barra_nombre_de_la_cuenta_conectada(String repositorio) {
		assertRechazado(new ContentInput(repositorio, PERFIL, null, null, UNA));
	}

	@Test
	void el_nombre_del_repositorio_llega_a_100_caracteres_y_no_a_101() {
		assertThat(ContentRules.check(new ContentInput(CUENTA + "/" + "a".repeat(100), PERFIL, null, null, UNA), CUENTA)
				.templateName()).hasSize(100);
		assertRechazado(new ContentInput(CUENTA + "/" + "a".repeat(101), PERFIL, null, null, UNA));
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"", "java21", "JAVA21-JUNIT", "JAVA21_JUNIT"})
	void el_perfil_es_uno_de_grading(String perfil) {
		assertRechazado(new ContentInput(CUENTA + "/tp1", perfil, null, null, UNA));
	}

	@ParameterizedTest
	@EnumSource(mode = EnumSource.Mode.EXCLUDE, names = "JAVA21_JUNIT")
	void un_perfil_que_no_se_ofrece_se_rechaza(GradingProfile perfil) {
		assertRechazado(contenido(perfil, null, null));
	}

	/** El máximo es el de la spec; el mínimo es el que {@code grading} exige al encolar. */
	@ParameterizedTest
	@EnumSource(names = "JAVA21_JUNIT")
	void el_tiempo_y_la_memoria_van_entre_el_minimo_y_el_maximo_del_perfil(GradingProfile perfil) {
		assertThat(ContentRules.check(contenido(perfil, perfil.maxTimeoutSeconds(), perfil.maxMemoryMb()), CUENTA)
				.memoryMb()).isEqualTo(perfil.maxMemoryMb());
		assertThat(ContentRules.check(contenido(perfil, perfil.minTimeoutSeconds(), perfil.minMemoryMb()), CUENTA)
				.timeoutSeconds()).isEqualTo(perfil.minTimeoutSeconds());

		assertRechazado(contenido(perfil, perfil.maxTimeoutSeconds() + 1, null));
		assertRechazado(contenido(perfil, perfil.minTimeoutSeconds() - 1, null));
		assertRechazado(contenido(perfil, null, perfil.maxMemoryMb() + 1));
		assertRechazado(contenido(perfil, null, perfil.minMemoryMb() - 1));
	}

	@Test
	void con_50_suites_entra_y_con_0_o_51_no() {
		assertThat(ContentRules.check(con(suites(50)), CUENTA).suites()).hasSize(50);

		assertRechazado(con(suites(51)));
		assertRechazado(con(List.of()));
		assertRechazado(con(null));
	}

	@Test
	void el_id_de_una_suite_llega_a_64_caracteres_no_termina_en_punto_y_no_se_repite() {
		assertThat(ContentRules.check(con(List.of(suite("a".repeat(64)), suite("A._-9"))), CUENTA).suites()).hasSize(2);

		for (String id : new String[] {"a".repeat(65), "termina.", "", ".a", "-a", "_a", "a b", "a/b", "ñ", null}) {
			assertRechazado(con(List.of(suite(id))));
		}
		assertRechazado(con(List.of(suite("a"), suite("a"))));
	}

	@Test
	void una_suite_lleva_de_1_a_100_selectores_sin_repetir() {
		assertThat(ContentRules.check(con(List.of(conSelectores(selectores(100)))), CUENTA).suites().getFirst()
				.selectors()).hasSize(100);

		assertRechazado(con(List.of(conSelectores(selectores(101)))));
		assertRechazado(con(List.of(conSelectores(List.of()))));
		assertRechazado(con(List.of(conSelectores(null))));
		assertRechazado(con(List.of(conSelectores(List.of("A", "A")))));
	}

	@Test
	void un_selector_llega_a_300_caracteres_contados_como_puntos_de_codigo() {
		for (String justo : new String[] {"a".repeat(300), "한".repeat(300), "😀".repeat(300)}) {
			assertThat(ContentRules.check(con(List.of(conSelectores(List.of(justo)))), CUENTA).suites().getFirst()
					.selectors()).containsExactly(justo);
			assertRechazado(con(List.of(conSelectores(List.of(justo + "a")))));
		}
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"", "a\nb", "a\tb", "a\u0000b", "a\u007f", "a\u200bb", "a\u202eb", "a\u2028b", "a\u00a0b",
			"a\ud83d", "\ude00", "a\ue000"})
	void un_selector_es_una_linea_que_se_ve_entera(String selector) {
		List<String> selectores = new ArrayList<>();
		selectores.add(selector);

		assertRechazado(con(List.of(conSelectores(selectores))));
	}

	@Test
	void el_tiempo_de_una_suite_va_de_1_segundo_al_maximo_del_perfil() {
		int maximo = GradingProfile.JAVA21_JUNIT.maxTimeoutSeconds();
		assertThat(ContentRules.check(con(List.of(suite("a", 1, 1), suite("b", maximo, 1))), CUENTA).suites()).hasSize(2);

		for (Integer segundos : new Integer[] {0, -1, maximo + 1, null}) {
			assertRechazado(con(List.of(suite("a", segundos, 1))));
		}
	}

	@Test
	void los_puntos_de_una_suite_van_de_1_a_1000() {
		assertThat(ContentRules.check(con(List.of(suite("a", 1, 1), suite("b", 1, 1000))), CUENTA).suites()).hasSize(2);

		for (Integer puntos : new Integer[] {0, -1, 1001, null}) {
			assertRechazado(con(List.of(suite("a", 1, puntos))));
		}
	}

	/** El borde es el de la columna {@code jsonb}: el texto con sus espacios, en bytes, con selectores en hangul. */
	@Test
	void las_suites_llegan_a_256_KiB_como_las_mide_la_base_y_no_a_un_byte_mas() {
		List<SuiteInput> justas = suitesQueGuardanExactamente(ContentRules.MAX_SUITES_BYTES);
		CheckedContent revisado = ContentRules.check(con(justas), CUENTA);
		assertThat(RunPlan.storedBytes(revisado.suites())).isEqualTo(256 * 1024);

		List<SuiteInput> pasadas = new ArrayList<>(justas);
		SuiteInput primera = pasadas.getFirst();
		pasadas.set(0, new SuiteInput(primera.id() + "x", primera.selectors(), primera.timeoutSeconds(),
				primera.points()));
		assertRechazado(con(pasadas));
	}

	@Test
	void falta_el_contenido_o_una_suite() {
		assertThatThrownBy(() -> ContentRules.check(null, CUENTA)).isInstanceOf(ProblemException.class);
		List<SuiteInput> conNula = new ArrayList<>();
		conNula.add(null);
		assertRechazado(con(conNula));
	}

	/**
	 * Tres suites de 100 selectores de 300 caracteres: cada carácter hangul en lugar de uno ASCII suma dos bytes, y
	 * un id un carácter más largo suma uno.
	 */
	private static List<SuiteInput> suitesQueGuardanExactamente(int bytes) {
		int sobran = bytes - (int) RunPlan.storedBytes(ContentRules.check(con(tres(0, "s")), CUENTA).suites());
		return tres(sobran / 2, sobran % 2 == 0 ? "s" : "ss");
	}

	private static List<SuiteInput> tres(int hangul, String primerId) {
		List<SuiteInput> suites = new ArrayList<>();
		int faltan = hangul;
		for (int s = 0; s < 3; s++) {
			List<String> selectores = new ArrayList<>();
			for (int i = 0; i < 100; i++) {
				int aca = Math.min(faltan, 296);
				faltan -= aca;
				selectores.add(String.format("%04d", i) + "한".repeat(aca) + "a".repeat(296 - aca));
			}
			suites.add(new SuiteInput(s == 0 ? primerId : "t" + s, selectores, 30, 1));
		}
		return suites;
	}

	private static ContentInput contenido(GradingProfile perfil, Integer segundos, Integer memoria) {
		return new ContentInput(CUENTA + "/tp1", perfil.key(), segundos, memoria, UNA);
	}

	private static ContentInput con(List<SuiteInput> suites) {
		return new ContentInput(CUENTA + "/tp1", PERFIL, null, null, suites);
	}

	private static SuiteInput suite(String id) {
		return new SuiteInput(id, List.of("CalculadoraTest"), 30, 10);
	}

	private static SuiteInput suite(String id, Integer segundos, Integer puntos) {
		return new SuiteInput(id, List.of("CalculadoraTest"), segundos, puntos);
	}

	private static SuiteInput conSelectores(List<String> selectores) {
		return new SuiteInput("a", selectores, 30, 10);
	}

	private static List<SuiteInput> suites(int cuantas) {
		return IntStream.range(0, cuantas).mapToObj(i -> suite("suite-" + i)).toList();
	}

	private static List<String> selectores(int cuantos) {
		return IntStream.range(0, cuantos).mapToObj(i -> "Test" + i).toList();
	}

	private static void assertRechazado(ContentInput contenido) {
		assertThatThrownBy(() -> ContentRules.check(contenido, CUENTA))
				.isInstanceOfSatisfying(ProblemException.class,
						e -> assertThat(e.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
	}
}
