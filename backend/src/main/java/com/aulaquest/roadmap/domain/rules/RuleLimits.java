package com.aulaquest.roadmap.domain.rules;

import java.util.HashSet;
import java.util.Set;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * Los topes de una regla ya leída, todos 400 {@code validation-error}. Del viejo
 * ({@code services/roadmap/src/main/java/com/utn/tpi/roadmap/rules/RuleTreeValidator.java:43-68}): un grupo sin
 * operandos ni XP mínima no pide nada y no se guarda, una hoja no se repite en el mismo grupo, y la profundidad llega
 * hasta 5 ({@code services/roadmap/src/main/resources/application.properties:334}). Nuevos ({@code spec.md}, "Reglas de
 * desbloqueo"; el viejo no tenía tope): hasta 20 operandos por grupo, 50 hojas por regla y XP mínima de 1 a
 * 10.000.000 (el viejo aceptaba 0 y cualquier positivo, {@code RuleTreeValidator.java:55}).
 *
 * <p>Lo que no se revisa acá porque pide el resto del camino (que la hoja exista, no sea contenido ni recuperación y
 * no cierre un ciclo) lo revisa quien guarda, con {@link DependencyGraph}.
 */
public final class RuleLimits {

	public static final int MAX_DEPTH = 5;
	public static final int MAX_OPERANDS = 20;
	public static final int MAX_LEAVES = 50;
	public static final long MIN_XP = 1;
	public static final long MAX_XP = 10_000_000;

	private RuleLimits() {
	}

	/** Revisa la regla entera; lanza {@code VALIDATION_ERROR} con lo primero que no cumple. */
	public static Rule.Group check(Rule.Group rule) {
		if (rule.depth() > MAX_DEPTH) {
			throw invalid("Una regla tiene como mucho " + MAX_DEPTH + " niveles de grupos.");
		}
		if (rule.leaves().size() > MAX_LEAVES) {
			throw invalid("Una regla nombra como mucho " + MAX_LEAVES + " nodos o secciones.");
		}
		checkGroup(rule);
		return rule;
	}

	private static void checkGroup(Rule.Group group) {
		if (group.operands().size() > MAX_OPERANDS) {
			throw invalid("Un grupo tiene como mucho " + MAX_OPERANDS + " operandos.");
		}
		if (group.minXp() != null && (group.minXp() < MIN_XP || group.minXp() > MAX_XP)) {
			throw invalid("La XP mínima va de " + MIN_XP + " a " + MAX_XP + ".");
		}
		if (group.operands().isEmpty() && group.minXp() == null) {
			throw invalid("Un grupo sin operandos tiene que pedir XP mínima.");
		}
		Set<Rule> seen = new HashSet<>();
		for (Rule operand : group.operands()) {
			if (operand instanceof Rule.Group inner) {
				checkGroup(inner);
			} else if (!seen.add(operand)) {
				throw invalid("Un grupo nombra dos veces el mismo nodo o la misma sección.");
			}
		}
	}

	static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}
}
