package com.aulaquest.challenges.domain.rules;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Qué intento corregido da la nota de un alumno en un desafío
 * ({@code ec/shared/domain/enums/CountedAttempt.java:8-12}), con las reglas del viejo
 * ({@code ec/progress/service/ProgressRules.java:408-463}): los intentos van en el orden de su número;
 * {@code BEST} es la nota más alta y, empatada, la primera; {@code LAST}, el último corregido;
 * {@code FIRST_PASSED}, el primero aprobado, o ninguno.
 */
public enum CountedAttempt {
	BEST,
	LAST,
	FIRST_PASSED;

	/** Un intento corregido, para elegir. */
	public record Graded(UUID id, int number, BigDecimal score, boolean passed) {

		public Graded {
			Objects.requireNonNull(id);
			Objects.requireNonNull(score);
		}
	}

	/** El intento que cuenta entre los corregidos, en cualquier orden; vacío si no hay ninguno que cuente. */
	public Optional<Graded> select(List<Graded> graded) {
		List<Graded> ordered = graded.stream().sorted(Comparator.comparingInt(Graded::number)).toList();
		if (ordered.isEmpty()) {
			return Optional.empty();
		}
		return switch (this) {
			case BEST -> {
				Graded best = ordered.getFirst();
				for (Graded candidate : ordered) {
					if (candidate.score().compareTo(best.score()) > 0) {
						best = candidate;
					}
				}
				yield Optional.of(best);
			}
			case LAST -> Optional.of(ordered.getLast());
			case FIRST_PASSED -> ordered.stream().filter(Graded::passed).findFirst();
		};
	}
}
