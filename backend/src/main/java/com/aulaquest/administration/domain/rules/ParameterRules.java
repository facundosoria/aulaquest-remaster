package com.aulaquest.administration.domain.rules;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Si un valor cumple la regla de su parámetro. No lanza: devuelve la lista de errores, vacía si el
 * valor se acepta. El valor llega como lo dejó JSON: números, textos, booleanos, mapas, listas o
 * {@code null}.
 *
 * <p>Las reglas salen de {@code *Rules.java} de {@code services/backoffice}. Un texto con un número
 * ({@code "5"}) no es un número.
 */
public final class ParameterRules {

	static final int MAX_DIFFICULTIES = 10;
	static final long MAX_DIFFICULTY_XP = 10_000;
	static final int MAX_LEVELS = 10;
	static final long MAX_LEVEL_XP = 1_000_000;
	static final int MAX_LIVES = 10;
	static final BigDecimal MAX_PERCENTAGE = BigDecimal.valueOf(100);

	private static final Pattern DIFFICULTY_NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_]{0,31}");
	private static final Pattern LEVEL_KEY = Pattern.compile("level_(\\d{1,6})");
	/** Minúsculas, al menos un punto, cada parte de hasta 63 sin guion en las puntas; hasta 253 en total. */
	private static final Pattern DOMAIN = Pattern.compile(
			"(?=.{1,253}$)[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+");

	private ParameterRules() {
	}

	public static List<RuleError> check(ValueRule rule, Object value) {
		if (value == null) {
			return List.of(RuleError.ofValue("Falta el valor."));
		}
		List<RuleError> errors = new ArrayList<>();
		switch (rule) {
			case ValueRule.IntegerRange range -> checkInteger(range.min(), range.max(), value, RuleError.VALUE, errors);
			case ValueRule.DecimalRange range -> checkDecimal(range, value, errors);
			case ValueRule.Flag flag -> {
				if (!(value instanceof Boolean)) {
					errors.add(RuleError.ofValue("Tiene que ser true o false."));
				}
			}
			case ValueRule.Text text -> checkText(text, value, errors);
			case ValueRule.Items items -> checkItems(items, value, errors);
			case ValueRule.DifficultyXp difficulties -> checkDifficultyXp(difficulties, value, errors);
			case ValueRule.CatalogAmounts amounts -> checkCatalogAmounts(value, errors);
			case ValueRule.LevelCurve curve -> checkLevelCurve(value, errors);
			case ValueRule.Lives lives -> checkLives(value, errors);
			case ValueRule.Tolerance tolerance -> checkTolerance(value, errors);
			case ValueRule.EmailDomains domains -> checkEmailDomains(value, errors);
		}
		return List.copyOf(errors);
	}

	/**
	 * El valor como se guarda: un número sin decimales ({@code 5.0}) pasa a entero ({@code 5}), a
	 * cualquier profundidad. Lo demás queda igual. Se aplica después de {@link #check}.
	 */
	public static Object normalize(Object value) {
		if (value instanceof Number number) {
			BigDecimal decimal = Numbers.decimalOf(number);
			return decimal != null && Numbers.isWhole(decimal) && Numbers.fitsLong(decimal) ? (Object) decimal.longValueExact() : value;
		}
		if (value instanceof Map<?, ?> map) {
			Map<Object, Object> normalized = new LinkedHashMap<>();
			map.forEach((key, entry) -> normalized.put(key, normalize(entry)));
			return normalized;
		}
		if (value instanceof List<?> list) {
			return list.stream().map(ParameterRules::normalize).toList();
		}
		return value;
	}

	// --- Tipos simples ---

	/** @return el entero, o {@code null} si no lo era o estaba fuera de rango (ya anotado en {@code errors}) */
	private static Long checkInteger(long min, long max, Object value, String field, List<RuleError> errors) {
		BigDecimal decimal = value instanceof Number number ? Numbers.decimalOf(number) : null;
		if (decimal == null || !Numbers.isWhole(decimal)) {
			errors.add(new RuleError(field, "Tiene que ser un número entero."));
			return null;
		}
		if (decimal.compareTo(BigDecimal.valueOf(min)) < 0 || decimal.compareTo(BigDecimal.valueOf(max)) > 0) {
			errors.add(new RuleError(field, "Tiene que estar entre " + min + " y " + max + "."));
			return null;
		}
		return decimal.longValueExact();
	}

	private static void checkDecimal(ValueRule.DecimalRange range, Object value, List<RuleError> errors) {
		BigDecimal decimal = value instanceof Number number ? Numbers.decimalOf(number) : null;
		if (decimal == null) {
			errors.add(RuleError.ofValue("Tiene que ser un número."));
			return;
		}
		if (range.min() != null && decimal.compareTo(range.min()) < 0) {
			errors.add(RuleError.ofValue("Tiene que ser al menos " + range.min().toPlainString() + "."));
		}
		if (range.max() != null && decimal.compareTo(range.max()) > 0) {
			errors.add(RuleError.ofValue("Tiene que ser como mucho " + range.max().toPlainString() + "."));
		}
	}

	private static void checkText(ValueRule.Text rule, Object value, List<RuleError> errors) {
		if (!(value instanceof String text) || text.isBlank()) {
			errors.add(RuleError.ofValue("Tiene que ser un texto no vacío."));
		} else if (text.length() > rule.maxLength()) {
			errors.add(RuleError.ofValue("Admite hasta " + rule.maxLength() + " caracteres."));
		}
	}

	private static void checkItems(ValueRule.Items rule, Object value, List<RuleError> errors) {
		if (!(value instanceof List<?> list)) {
			errors.add(RuleError.ofValue("Tiene que ser una lista."));
		} else if (list.size() < rule.minItems() || list.size() > rule.maxItems()) {
			errors.add(RuleError.ofValue("Tiene que tener entre " + rule.minItems() + " y " + rule.maxItems() + " elementos."));
		}
	}

	// --- Objetos ---

	private static void checkDifficultyXp(ValueRule.DifficultyXp rule, Object value, List<RuleError> errors) {
		Map<?, ?> map = nonEmptyObject(value, "Tiene que ser un objeto con la XP de cada dificultad.", errors);
		if (map == null) {
			return;
		}
		if (map.size() > MAX_DIFFICULTIES) {
			errors.add(RuleError.ofValue("Admite hasta " + MAX_DIFFICULTIES + " dificultades."));
		}
		Map<String, Long> xpByName = new HashMap<>();
		Set<Long> seenXp = new HashSet<>();
		for (Map.Entry<?, ?> entry : map.entrySet()) {
			String name = String.valueOf(entry.getKey());
			if (!DIFFICULTY_NAME.matcher(name).matches()) {
				errors.add(RuleError.ofField(name,
						"El nombre de una dificultad empieza con letra y lleva letras, dígitos o _ (hasta 32)."));
			}
			Long xp = checkInteger(0, MAX_DIFFICULTY_XP, entry.getValue(), RuleError.VALUE + "." + name, errors);
			if (xp != null) {
				xpByName.put(name, xp);
				if (!seenXp.add(xp)) {
					errors.add(RuleError.ofField(name, "Cada dificultad lleva una XP distinta."));
				}
			}
		}
		if (!map.keySet().containsAll(rule.base())) {
			errors.add(RuleError.ofValue("Tiene que conservar las dificultades " + String.join(", ", rule.base()) + "."));
			return;
		}
		for (int i = 1; i < rule.base().size(); i++) {
			Long previous = xpByName.get(rule.base().get(i - 1));
			Long current = xpByName.get(rule.base().get(i));
			if (previous != null && current != null && current <= previous) {
				errors.add(RuleError.ofValue("La XP tiene que crecer de " + String.join(" a ", rule.base()) + "."));
				return;
			}
		}
	}

	private static void checkCatalogAmounts(Object value, List<RuleError> errors) {
		Map<?, ?> map = nonEmptyObject(value, "Tiene que ser un objeto con un monto por elemento.", errors);
		if (map != null) {
			map.forEach((name, amount) -> checkInteger(0, Integer.MAX_VALUE, amount, RuleError.VALUE + "." + name, errors));
		}
	}

	private static void checkLevelCurve(Object value, List<RuleError> errors) {
		Map<?, ?> map = nonEmptyObject(value, "Tiene que ser un objeto con la XP de cada nivel (level_1, level_2…).", errors);
		if (map == null) {
			return;
		}
		if (map.size() > MAX_LEVELS) {
			errors.add(RuleError.ofValue("Admite hasta " + MAX_LEVELS + " niveles."));
		}
		TreeMap<Integer, Long> xpByLevel = new TreeMap<>();
		boolean complete = true;
		for (Map.Entry<?, ?> entry : map.entrySet()) {
			Matcher key = LEVEL_KEY.matcher(String.valueOf(entry.getKey()));
			if (!key.matches()) {
				errors.add(RuleError.ofField(entry.getKey(), "Los niveles se llaman level_1, level_2…"));
				complete = false;
				continue;
			}
			Long xp = checkInteger(0, MAX_LEVEL_XP, entry.getValue(), RuleError.VALUE + "." + entry.getKey(), errors);
			if (xpByLevel.containsKey(Integer.parseInt(key.group(1)))) {
				errors.add(RuleError.ofField(entry.getKey(), "Hay dos niveles con el número " + Integer.parseInt(key.group(1)) + "."));
				complete = false;
			} else if (xp == null) {
				complete = false;
			} else {
				xpByLevel.put(Integer.parseInt(key.group(1)), xp);
			}
		}
		if (!complete) {
			return;
		}
		int expected = 1;
		for (int number : xpByLevel.keySet()) {
			if (number != expected++) {
				errors.add(RuleError.ofValue("Los niveles van numerados 1, 2, 3… sin saltos."));
				return;
			}
		}
		List<Long> xp = new ArrayList<>(xpByLevel.values());
		if (xp.getFirst() != 0) {
			errors.add(RuleError.ofValue("El primer nivel empieza en 0 XP."));
		}
		for (int i = 1; i < xp.size(); i++) {
			if (xp.get(i) <= xp.get(i - 1)) {
				errors.add(RuleError.ofValue("La XP tiene que crecer de un nivel al siguiente."));
				return;
			}
		}
	}

	private static void checkLives(Object value, List<RuleError> errors) {
		Map<?, ?> map = objectWithFields(value, List.of("initial_lives", "max_lives"), errors);
		if (map == null) {
			return;
		}
		Long initial = checkInteger(0, MAX_LIVES, map.get("initial_lives"), "value.initial_lives", errors);
		Long max = checkInteger(0, MAX_LIVES, map.get("max_lives"), "value.max_lives", errors);
		if (initial != null && max != null && initial > max) {
			errors.add(RuleError.ofValue("Las vidas iniciales no pueden ser más que el máximo."));
		}
	}

	private static void checkTolerance(Object value, List<RuleError> errors) {
		Map<?, ?> map = objectWithFields(value, List.of("average", "dimension"), errors);
		if (map == null) {
			return;
		}
		BigDecimal average = percentage(map.get("average"), "value.average", errors);
		BigDecimal dimension = percentage(map.get("dimension"), "value.dimension", errors);
		if (average != null && dimension != null && average.compareTo(dimension) > 0) {
			errors.add(RuleError.ofValue("La tolerancia del promedio no puede ser mayor que la de cada dimensión."));
		}
	}

	/** Mayor que 0 y hasta 100. */
	private static BigDecimal percentage(Object value, String field, List<RuleError> errors) {
		BigDecimal decimal = value instanceof Number number ? Numbers.decimalOf(number) : null;
		if (decimal == null || decimal.signum() <= 0 || decimal.compareTo(MAX_PERCENTAGE) > 0) {
			errors.add(new RuleError(field, "Tiene que ser un número mayor que 0 y hasta 100."));
			return null;
		}
		return decimal;
	}

	private static void checkEmailDomains(Object value, List<RuleError> errors) {
		if (!(value instanceof List<?> domains)) {
			errors.add(RuleError.ofValue("Tiene que ser una lista de dominios (vacía, para no restringir)."));
			return;
		}
		Set<Object> seen = new HashSet<>();
		for (int i = 0; i < domains.size(); i++) {
			Object domain = domains.get(i);
			if (!(domain instanceof String text) || !DOMAIN.matcher(text).matches()) {
				errors.add(RuleError.ofField(i, "\"" + domain + "\" no es un dominio en minúsculas con al menos un punto."));
			} else if (!seen.add(text)) {
				errors.add(RuleError.ofField(i, "El dominio " + text + " está repetido."));
			}
		}
	}

	private static Map<?, ?> nonEmptyObject(Object value, String expected, List<RuleError> errors) {
		if (!(value instanceof Map<?, ?> map)) {
			errors.add(RuleError.ofValue(expected));
			return null;
		}
		if (map.isEmpty()) {
			errors.add(RuleError.ofValue("No puede estar vacío."));
			return null;
		}
		return map;
	}

	/** Un objeto con exactamente esos campos: ni falta ni sobra ninguno. */
	private static Map<?, ?> objectWithFields(Object value, List<String> fields, List<RuleError> errors) {
		if (!(value instanceof Map<?, ?> map)) {
			errors.add(RuleError.ofValue("Tiene que ser un objeto con " + String.join(" y ", fields) + "."));
			return null;
		}
		int before = errors.size();
		for (String field : fields) {
			if (!map.containsKey(field)) {
				errors.add(RuleError.ofField(field, "Falta este campo."));
			}
		}
		for (Object field : map.keySet()) {
			if (!fields.contains(field)) {
				errors.add(RuleError.ofField(field, "Este campo no va."));
			}
		}
		return errors.size() == before ? map : null;
	}
}
