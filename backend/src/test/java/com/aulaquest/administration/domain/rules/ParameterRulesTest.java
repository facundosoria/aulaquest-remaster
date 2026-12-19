package com.aulaquest.administration.domain.rules;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static java.util.stream.Collectors.toMap;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Cada regla de los parámetros, con el caso de borde que pasa y el que no. Sin Spring ni base. */
class ParameterRulesTest {

	private static final ValueRule PERCENTAGE = new ValueRule.IntegerRange(0, 100);
	private static final ValueRule POSITIVE = new ValueRule.IntegerRange(1, Integer.MAX_VALUE);
	private static final ValueRule XP_PAR_01 = new ValueRule.DifficultyXp(List.of("easy", "medium", "hard"));
	private static final ValueRule XP_PAR_02 = new ValueRule.DifficultyXp(List.of("low", "medium", "high"));
	private static final ValueRule AMOUNTS = new ValueRule.CatalogAmounts();
	private static final ValueRule CURVE = new ValueRule.LevelCurve();
	private static final ValueRule LIVES = new ValueRule.Lives();
	private static final ValueRule TOLERANCE = new ValueRule.Tolerance();
	private static final ValueRule DOMAINS = new ValueRule.EmailDomains();

	@Test
	void ningun_parametro_acepta_null() {
		for (ValueRule rule : List.of(PERCENTAGE, new ValueRule.Flag(), new ValueRule.Text(10), XP_PAR_01, CURVE, DOMAINS)) {
			assertThat(ParameterRules.check(rule, null)).extracting(RuleError::message).containsExactly("Falta el valor.");
		}
	}

	@Nested
	class Entero {

		@Test
		void un_porcentaje_va_de_0_a_100() {
			accepted(PERCENTAGE, 0);
			accepted(PERCENTAGE, 100);
			rejected(PERCENTAGE, -1, "value", "Tiene que estar entre 0 y 100.");
			rejected(PERCENTAGE, 101, "value", "Tiene que estar entre 0 y 100.");
			rejected(PERCENTAGE, 120, "value", "Tiene que estar entre 0 y 100.");
		}

		@Test
		void hasta_el_maximo_de_un_int() {
			accepted(POSITIVE, 1);
			accepted(POSITIVE, 2_147_483_647L);
			rejected(POSITIVE, 0, "value", "Tiene que estar entre 1 y 2147483647.");
			rejected(POSITIVE, 2_147_483_648L, "value", "Tiene que estar entre 1 y 2147483647.");
			rejected(POSITIVE, new BigInteger("99999999999999999999999"), "value", "Tiene que estar entre 1 y 2147483647.");
		}

		@Test
		void un_numero_con_decimales_en_cero_es_entero_y_uno_con_decimales_no() {
			accepted(PERCENTAGE, 50.0);
			accepted(PERCENTAGE, new BigDecimal("50.000"));
			rejected(PERCENTAGE, 50.5, "value", "Tiene que ser un número entero.");
			rejected(PERCENTAGE, Double.NaN, "value", "Tiene que ser un número entero.");
		}

		@Test
		void un_texto_o_un_booleano_no_es_un_numero() {
			rejected(PERCENTAGE, "50", "value", "Tiene que ser un número entero.");
			rejected(PERCENTAGE, true, "value", "Tiene que ser un número entero.");
			rejected(PERCENTAGE, List.of(5), "value", "Tiene que ser un número entero.");
		}
	}

	@Test
	void decimal_con_limites() {
		ValueRule rule = new ValueRule.DecimalRange(new BigDecimal("0.5"), new BigDecimal("10"));
		accepted(rule, 0.5);
		accepted(rule, 10);
		accepted(rule, new BigDecimal("7.25"));
		rejected(rule, 0.49, "value", "Tiene que ser al menos 0.5.");
		rejected(rule, 10.01, "value", "Tiene que ser como mucho 10.");
		rejected(rule, "5", "value", "Tiene que ser un número.");
		accepted(new ValueRule.DecimalRange(null, null), -1e9);
	}

	@Test
	void booleano() {
		accepted(new ValueRule.Flag(), true);
		accepted(new ValueRule.Flag(), false);
		rejected(new ValueRule.Flag(), "true", "value", "Tiene que ser true o false.");
		rejected(new ValueRule.Flag(), 1, "value", "Tiene que ser true o false.");
	}

	@Test
	void texto_no_vacio_y_con_largo_maximo() {
		ValueRule rule = new ValueRule.Text(7);
		accepted(rule, "mensual");
		rejected(rule, "semanal1", "value", "Admite hasta 7 caracteres.");
		rejected(rule, "", "value", "Tiene que ser un texto no vacío.");
		rejected(rule, "   ", "value", "Tiene que ser un texto no vacío.");
		rejected(rule, 5, "value", "Tiene que ser un texto no vacío.");
	}

	@Test
	void lista_con_cantidad_de_elementos() {
		ValueRule rule = new ValueRule.Items(1, 2);
		accepted(rule, List.of("a"));
		accepted(rule, List.of("a", 2));
		rejected(rule, List.of(), "value", "Tiene que tener entre 1 y 2 elementos.");
		rejected(rule, List.of(1, 2, 3), "value", "Tiene que tener entre 1 y 2 elementos.");
		rejected(rule, Map.of("a", 1), "value", "Tiene que ser una lista.");
	}

	@Nested
	class XpPorDificultad {

		@Test
		void los_valores_de_fabrica_pasan() {
			accepted(XP_PAR_01, Map.of("easy", 100, "medium", 250, "hard", 500));
			accepted(XP_PAR_02, Map.of("low", 10, "medium", 20, "high", 30));
		}

		@Test
		void se_pueden_sumar_dificultades_hasta_diez() {
			accepted(XP_PAR_01, difficulties(10));
			rejected(XP_PAR_01, difficulties(11), "value", "Admite hasta 10 dificultades.");
		}

		@Test
		void la_xp_va_de_0_a_10000() {
			accepted(XP_PAR_01, Map.of("easy", 0, "medium", 5000, "hard", 10_000));
			rejected(XP_PAR_01, Map.of("easy", 100, "medium", 250, "hard", 10_001), "value.hard", "Tiene que estar entre 0 y 10000.");
			rejected(XP_PAR_01, Map.of("easy", -1, "medium", 250, "hard", 500), "value.easy", "Tiene que estar entre 0 y 10000.");
			rejected(XP_PAR_01, Map.of("easy", 100.5, "medium", 250, "hard", 500), "value.easy", "Tiene que ser un número entero.");
			rejected(XP_PAR_01, Map.of("easy", "100", "medium", 250, "hard", 500), "value.easy", "Tiene que ser un número entero.");
		}

		@Test
		void el_nombre_empieza_con_letra_y_tiene_hasta_32() {
			String name32 = "a".repeat(32);
			accepted(XP_PAR_01, Map.of("easy", 100, "medium", 250, "hard", 500, name32, 900, "Muy_dificil_2", 1000));
			rejected(XP_PAR_01, Map.of("easy", 100, "medium", 250, "hard", 500, "a" + name32, 900), "value.a" + name32,
					"El nombre de una dificultad empieza con letra y lleva letras, dígitos o _ (hasta 32).");
			rejected(XP_PAR_01, Map.of("easy", 100, "medium", 250, "hard", 500, "1extra", 900), "value.1extra",
					"El nombre de una dificultad empieza con letra y lleva letras, dígitos o _ (hasta 32).");
			rejected(XP_PAR_01, Map.of("easy", 100, "medium", 250, "hard", 500, "muy-dificil", 900), "value.muy-dificil",
					"El nombre de una dificultad empieza con letra y lleva letras, dígitos o _ (hasta 32).");
		}

		@Test
		void cada_dificultad_tiene_una_xp_distinta() {
			assertThat(ParameterRules.check(XP_PAR_01, Map.of("easy", 100, "medium", 250, "hard", 500, "extra", 250)))
					.extracting(RuleError::message).contains("Cada dificultad lleva una XP distinta.");
		}

		@Test
		void conserva_las_de_fabrica_y_crecen_en_ese_orden() {
			rejected(XP_PAR_01, Map.of("easy", 100, "medium", 250), "value", "Tiene que conservar las dificultades easy, medium, hard.");
			rejected(XP_PAR_02, Map.of("easy", 100, "medium", 250, "hard", 500), "value",
					"Tiene que conservar las dificultades low, medium, high.");
			rejected(XP_PAR_01, Map.of("easy", 300, "medium", 250, "hard", 500), "value", "La XP tiene que crecer de easy a medium a hard.");
			rejected(XP_PAR_01, Map.of("easy", 100, "medium", 600, "hard", 500), "value", "La XP tiene que crecer de easy a medium a hard.");
			// Una dificultad agregada no tiene que respetar el orden de las de fábrica.
			accepted(XP_PAR_01, Map.of("easy", 100, "medium", 250, "hard", 500, "intro", 50));
		}

		@Test
		void tiene_que_ser_un_objeto_con_algo() {
			rejected(XP_PAR_01, Map.of(), "value", "No puede estar vacío.");
			rejected(XP_PAR_01, List.of(100, 250, 500), "value", "Tiene que ser un objeto con la XP de cada dificultad.");
		}

		private static Map<String, Object> difficulties(int count) {
			Map<String, Object> map = new LinkedHashMap<>(Map.of("easy", 100, "medium", 250, "hard", 500));
			IntStream.rangeClosed(1, count - 3).forEach(i -> map.put("extra_" + i, 1000 + i));
			return map;
		}
	}

	@Test
	void montos_de_catalogo_de_0_al_maximo_de_un_int() {
		accepted(AMOUNTS, Map.of("mandatory", 100, "optional", 50));
		accepted(AMOUNTS, Map.of("avatarBorder", 0, "badgeGlow", 2_147_483_647L));
		rejected(AMOUNTS, Map.of("avatarBorder", 2_147_483_648L), "value.avatarBorder", "Tiene que estar entre 0 y 2147483647.");
		rejected(AMOUNTS, Map.of("avatarBorder", -1), "value.avatarBorder", "Tiene que estar entre 0 y 2147483647.");
		rejected(AMOUNTS, Map.of("avatarBorder", 1.5), "value.avatarBorder", "Tiene que ser un número entero.");
		rejected(AMOUNTS, Map.of("avatarBorder", "150"), "value.avatarBorder", "Tiene que ser un número entero.");
		rejected(AMOUNTS, Map.of(), "value", "No puede estar vacío.");
		rejected(AMOUNTS, 150, "value", "Tiene que ser un objeto con un monto por elemento.");
	}

	@Nested
	class CurvaDeNiveles {

		@Test
		void la_curva_de_fabrica_pasa() {
			accepted(CURVE, curve(0, 100, 300, 600, 1000, 2000, 3500, 5500, 8000, 12000));
		}

		@Test
		void de_uno_a_diez_niveles() {
			accepted(CURVE, curve(0));
			rejected(CURVE, curve(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10), "value", "Admite hasta 10 niveles.");
			rejected(CURVE, Map.of(), "value", "No puede estar vacío.");
		}

		@Test
		void el_primero_en_cero_y_siempre_creciendo() {
			rejected(CURVE, curve(10, 100), "value", "El primer nivel empieza en 0 XP.");
			rejected(CURVE, curve(0, 500, 300), "value", "La XP tiene que crecer de un nivel al siguiente.");
			rejected(CURVE, curve(0, 500, 500), "value", "La XP tiene que crecer de un nivel al siguiente.");
		}

		@Test
		void hasta_un_millon() {
			accepted(CURVE, curve(0, 1_000_000));
			rejected(CURVE, curve(0, 1_000_001), "value.level_2", "Tiene que estar entre 0 y 1000000.");
			rejected(CURVE, curve(0, "100"), "value.level_2", "Tiene que ser un número entero.");
		}

		@Test
		void las_claves_son_level_n_sin_repetir_ni_saltear() {
			rejected(CURVE, Map.of("level_1", 0, "nivel_2", 100), "value.nivel_2", "Los niveles se llaman level_1, level_2…");
			rejected(CURVE, Map.of("level_1", 0, "level_", 100), "value.level_", "Los niveles se llaman level_1, level_2…");
			assertThat(ParameterRules.check(CURVE, Map.of("level_1", 0, "level_01", 100)))
					.extracting(RuleError::message).containsExactly("Hay dos niveles con el número 1.");
			rejected(CURVE, Map.of("level_1", 0, "level_3", 100), "value", "Los niveles van numerados 1, 2, 3… sin saltos.");
			rejected(CURVE, Map.of("level_0", 0, "level_1", 100), "value", "Los niveles van numerados 1, 2, 3… sin saltos.");
		}

		@Test
		void una_lista_no_es_una_curva() {
			rejected(CURVE, List.of(0, 100), "value", "Tiene que ser un objeto con la XP de cada nivel (level_1, level_2…).");
		}

		private static Map<String, Object> curve(Object... xp) {
			return IntStream.range(0, xp.length).boxed()
					.collect(toMap(i -> "level_" + (i + 1), i -> xp[i], (a, b) -> a, LinkedHashMap::new));
		}
	}

	@Test
	void vidas_iniciales_hasta_el_maximo_y_el_maximo_hasta_diez() {
		accepted(LIVES, Map.of("initial_lives", 3, "max_lives", 3));
		accepted(LIVES, Map.of("initial_lives", 0, "max_lives", 0));
		accepted(LIVES, Map.of("initial_lives", 10, "max_lives", 10));
		accepted(LIVES, Map.of("initial_lives", 3.0, "max_lives", 5));
		rejected(LIVES, Map.of("initial_lives", 10, "max_lives", 11), "value.max_lives", "Tiene que estar entre 0 y 10.");
		rejected(LIVES, Map.of("initial_lives", 4, "max_lives", 3), "value", "Las vidas iniciales no pueden ser más que el máximo.");
		rejected(LIVES, Map.of("initial_lives", -1, "max_lives", 3), "value.initial_lives", "Tiene que estar entre 0 y 10.");
		rejected(LIVES, Map.of("initial_lives", 2.5, "max_lives", 3), "value.initial_lives", "Tiene que ser un número entero.");
		rejected(LIVES, Map.of("initial_lives", 3), "value.max_lives", "Falta este campo.");
		rejected(LIVES, Map.of("initial_lives", 3, "max_lives", 3, "bonus", 1), "value.bonus", "Este campo no va.");
		rejected(LIVES, 3, "value", "Tiene que ser un objeto con initial_lives y max_lives.");
	}

	@Test
	void tolerancia_mayor_que_cero_promedio_hasta_la_dimension_y_hasta_cien() {
		accepted(TOLERANCE, Map.of("average", 5, "dimension", 10));
		accepted(TOLERANCE, Map.of("average", 10, "dimension", 10));
		accepted(TOLERANCE, Map.of("average", 0.5, "dimension", 100));
		rejected(TOLERANCE, Map.of("average", 0, "dimension", 10), "value.average", "Tiene que ser un número mayor que 0 y hasta 100.");
		rejected(TOLERANCE, Map.of("average", 5, "dimension", 100.5), "value.dimension", "Tiene que ser un número mayor que 0 y hasta 100.");
		rejected(TOLERANCE, Map.of("average", 11, "dimension", 10), "value",
				"La tolerancia del promedio no puede ser mayor que la de cada dimensión.");
		rejected(TOLERANCE, Map.of("average", "5", "dimension", 10), "value.average", "Tiene que ser un número mayor que 0 y hasta 100.");
		rejected(TOLERANCE, Map.of("dimension", 10), "value.average", "Falta este campo.");
	}

	@Test
	void dominios_en_minusculas_con_un_punto_y_sin_repetir() {
		accepted(DOMAINS, List.of());
		accepted(DOMAINS, List.of("frc.utn.edu.ar", "aulaquest.test"));
		rejected(DOMAINS, List.of("FRC.utn.edu.ar"), "value.0", "\"FRC.utn.edu.ar\" no es un dominio en minúsculas con al menos un punto.");
		rejected(DOMAINS, List.of("localhost"), "value.0", "\"localhost\" no es un dominio en minúsculas con al menos un punto.");
		rejected(DOMAINS, List.of("a.test", "-a.test"), "value.1", "\"-a.test\" no es un dominio en minúsculas con al menos un punto.");
		rejected(DOMAINS, List.of(" a.test"), "value.0", "\" a.test\" no es un dominio en minúsculas con al menos un punto.");
		rejected(DOMAINS, List.of("@a.test"), "value.0", "\"@a.test\" no es un dominio en minúsculas con al menos un punto.");
		rejected(DOMAINS, List.of(5), "value.0", "\"5\" no es un dominio en minúsculas con al menos un punto.");
		rejected(DOMAINS, List.of("a.test", "a.test"), "value.1", "El dominio a.test está repetido.");
		rejected(DOMAINS, "a.test", "value", "Tiene que ser una lista de dominios (vacía, para no restringir).");
	}

	@Test
	void varios_errores_salen_juntos() {
		assertThat(ParameterRules.check(LIVES, Map.of("initial_lives", 11, "max_lives", -1)))
				.extracting(RuleError::field).containsExactly("value.initial_lives", "value.max_lives");
	}

	@Test
	void normalizar_deja_enteros_los_numeros_sin_decimales() {
		assertThat(ParameterRules.normalize(5.0)).isEqualTo(5L);
		assertThat(ParameterRules.normalize(Map.of("initial_lives", 3.0, "nested", List.of(2.0, 2.5))))
				.isEqualTo(Map.of("initial_lives", 3L, "nested", List.of(2L, 2.5)));
		assertThat(ParameterRules.normalize("5.0")).isEqualTo("5.0");
		assertThat(ParameterRules.normalize(true)).isEqualTo(true);
	}

	@Test
	void la_regla_se_lee_del_json_del_catalogo() {
		assertThat(ValueRule.of(ValueType.INTEGER, Map.of("min", 0, "max", 100))).isEqualTo(PERCENTAGE);
		assertThat(ValueRule.of(ValueType.OBJECT, Map.of("rule", "difficulty_xp", "base", List.of("low", "medium", "high"))))
				.isEqualTo(XP_PAR_02);
		assertThat(ValueRule.of(ValueType.OBJECT, Map.of("rule", "level_curve"))).isEqualTo(CURVE);
		assertThat(ValueRule.of(ValueType.OBJECT, Map.of("rule", "lives"))).isEqualTo(LIVES);
		assertThat(ValueRule.of(ValueType.OBJECT, Map.of("rule", "tolerance"))).isEqualTo(TOLERANCE);
		assertThat(ValueRule.of(ValueType.OBJECT, Map.of("rule", "catalog_amount"))).isEqualTo(AMOUNTS);
		assertThat(ValueRule.of(ValueType.LIST, Map.of("rule", "email_domains"))).isEqualTo(DOMAINS);
		assertThat(ValueRule.of(ValueType.TEXT, Map.of("max_length", 255))).isEqualTo(new ValueRule.Text(255));
		assertThat(ValueRule.of(ValueType.BOOLEAN, Map.of())).isEqualTo(new ValueRule.Flag());

		assertThatThrownBy(() -> ValueRule.of(ValueType.OBJECT, Map.of("rule", "otra"))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> ValueRule.of(ValueType.INTEGER, Map.of("min", 0))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> ValueRule.of(ValueType.INTEGER, Map.of("min", 5, "max", 1))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> ValueRule.of(ValueType.OBJECT, Map.of("rule", "difficulty_xp"))).isInstanceOf(IllegalArgumentException.class);
	}

	private static void accepted(ValueRule rule, Object value) {
		assertThat(ParameterRules.check(rule, value)).as("%s con %s", rule, value).isEmpty();
	}

	private static void rejected(ValueRule rule, Object value, String field, String message) {
		assertThat(ParameterRules.check(rule, value)).as("%s con %s", rule, value)
				.contains(new RuleError(field, message));
	}
}
