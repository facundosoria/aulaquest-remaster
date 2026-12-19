package com.aulaquest.administration.domain.rules;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * La regla de un parámetro, tal como la guarda el catálogo (columna {@code rules}, en JSON). Quién
 * la hace cumplir es {@link ParameterRules}.
 */
public sealed interface ValueRule {

	/** El tipo de valor que acepta esta regla. */
	ValueType type();

	/** Entero entre {@code min} y {@code max}, ambos incluidos. JSON: {@code {"min": 0, "max": 100}}. */
	record IntegerRange(long min, long max) implements ValueRule {
		public IntegerRange {
			if (min > max) {
				throw new IllegalArgumentException("min > max: " + min + " > " + max);
			}
		}

		@Override
		public ValueType type() {
			return ValueType.INTEGER;
		}
	}

	/** Número con o sin decimales; los límites son opcionales. JSON: {@code {"min": 0.5, "max": 10}}. */
	record DecimalRange(BigDecimal min, BigDecimal max) implements ValueRule {
		@Override
		public ValueType type() {
			return ValueType.DECIMAL;
		}
	}

	/** {@code true} o {@code false}. JSON: {@code {}}. */
	record Flag() implements ValueRule {
		@Override
		public ValueType type() {
			return ValueType.BOOLEAN;
		}
	}

	/** Texto no vacío de hasta {@code maxLength} caracteres. JSON: {@code {"max_length": 255}}. */
	record Text(int maxLength) implements ValueRule {
		@Override
		public ValueType type() {
			return ValueType.TEXT;
		}
	}

	/** Lista de cualquier cosa, con un largo entre los dos límites. JSON: {@code {"min_items": 0, "max_items": 10}}. */
	record Items(int minItems, int maxItems) implements ValueRule {
		@Override
		public ValueType type() {
			return ValueType.LIST;
		}
	}

	/**
	 * XP por dificultad ({@code PAR-01}, {@code PAR-02}). {@code base} son las dificultades de
	 * fábrica, de la más fácil a la más difícil. JSON:
	 * {@code {"rule": "difficulty_xp", "base": ["easy", "medium", "hard"]}}.
	 */
	record DifficultyXp(List<String> base) implements ValueRule {
		public DifficultyXp {
			base = List.copyOf(base);
		}

		@Override
		public ValueType type() {
			return ValueType.OBJECT;
		}
	}

	/** Montos de un catálogo: monedas, precios ({@code PAR-03}, {@code PAR-07}). JSON: {@code {"rule": "catalog_amount"}}. */
	record CatalogAmounts() implements ValueRule {
		@Override
		public ValueType type() {
			return ValueType.OBJECT;
		}
	}

	/** Curva de niveles ({@code PAR-09}). JSON: {@code {"rule": "level_curve"}}. */
	record LevelCurve() implements ValueRule {
		@Override
		public ValueType type() {
			return ValueType.OBJECT;
		}
	}

	/** Vidas iniciales y máximo ({@code PAR-12}). JSON: {@code {"rule": "lives"}}. */
	record Lives() implements ValueRule {
		@Override
		public ValueType type() {
			return ValueType.OBJECT;
		}
	}

	/** Tolerancia de calibración ({@code PAR-14}). JSON: {@code {"rule": "tolerance"}}. */
	record Tolerance() implements ValueRule {
		@Override
		public ValueType type() {
			return ValueType.OBJECT;
		}
	}

	/** Dominios de correo institucional ({@code PAR-26}). JSON: {@code {"rule": "email_domains"}}. */
	record EmailDomains() implements ValueRule {
		@Override
		public ValueType type() {
			return ValueType.LIST;
		}
	}

	/**
	 * Lee la regla del catálogo. Un catálogo mal escrito es un error de programación: lanza
	 * {@link IllegalArgumentException}.
	 */
	static ValueRule of(ValueType type, Map<String, ?> json) {
		Object rule = json.get("rule");
		return switch (type) {
			case INTEGER -> new IntegerRange(longOf(json, "min"), longOf(json, "max"));
			case DECIMAL -> new DecimalRange(decimalOrNull(json, "min"), decimalOrNull(json, "max"));
			case BOOLEAN -> new Flag();
			case TEXT -> new Text((int) longOf(json, "max_length"));
			case LIST -> "email_domains".equals(rule) ? new EmailDomains()
					: new Items((int) longOf(json, "min_items"), (int) longOf(json, "max_items"));
			case OBJECT -> switch (String.valueOf(rule)) {
				case "difficulty_xp" -> new DifficultyXp(baseOf(json));
				case "catalog_amount" -> new CatalogAmounts();
				case "level_curve" -> new LevelCurve();
				case "lives" -> new Lives();
				case "tolerance" -> new Tolerance();
				default -> throw new IllegalArgumentException("Regla de objeto desconocida: " + rule);
			};
		};
	}

	private static long longOf(Map<String, ?> json, String field) {
		if (!(json.get(field) instanceof Number number)) {
			throw new IllegalArgumentException("Falta " + field + " en la regla " + json);
		}
		return number.longValue();
	}

	private static BigDecimal decimalOrNull(Map<String, ?> json, String field) {
		return json.get(field) instanceof Number number ? new BigDecimal(number.toString()) : null;
	}

	private static List<String> baseOf(Map<String, ?> json) {
		if (!(json.get("base") instanceof List<?> base) || base.isEmpty()) {
			throw new IllegalArgumentException("Falta base en la regla " + json);
		}
		return base.stream().map(String::valueOf).toList();
	}
}
