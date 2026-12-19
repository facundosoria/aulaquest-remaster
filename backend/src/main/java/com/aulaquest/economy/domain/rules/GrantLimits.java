package com.aulaquest.economy.domain.rules;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * Los topes de un ajuste manual, con los valores de fábrica del viejo: 1.000.000 por alumno
 * ({@code acc/services/catalog/ParameterCatalog.java:35-37}, {@code acc/services/impl/coins/CoinGrantWriter.java:149-150})
 * y 200 alumnos por operación ({@code acc-props:109}, {@code CoinGrantWriter.java:152-155}).
 */
public final class GrantLimits {

	public static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000");
	public static final int MAX_STUDENTS = 200;

	private GrantLimits() {
	}

	/** El monto por alumno: positivo, hasta dos decimales y hasta 1.000.000. */
	public static BigDecimal amount(BigDecimal value) {
		return Coins.amount(value, MAX_AMOUNT);
	}

	/**
	 * Los alumnos de un ajuste: de 1 a 200, sin repetir y sin vacíos.
	 *
	 * @return la misma lista, en el mismo orden
	 */
	public static List<UUID> students(List<UUID> studentIds) {
		if (studentIds == null || studentIds.isEmpty()) {
			throw invalid("Falta al menos un alumno.");
		}
		if (studentIds.size() > MAX_STUDENTS) {
			throw invalid("Un ajuste es para hasta " + MAX_STUDENTS + " alumnos.");
		}
		Set<UUID> seen = new HashSet<>();
		for (UUID id : studentIds) {
			if (id == null) {
				throw invalid("Hay un alumno vacío en la lista.");
			}
			if (!seen.add(id)) {
				throw invalid("El alumno " + id + " está dos veces en la lista.");
			}
		}
		return List.copyOf(studentIds);
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}
}
