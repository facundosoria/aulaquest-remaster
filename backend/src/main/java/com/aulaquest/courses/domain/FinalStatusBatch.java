package com.aulaquest.courses.domain;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * Un lote de condiciones finales ya revisado: entre 1 y {@link #MAX_ITEMS}, cada uno con su inscripción
 * y su condición, y sin repetir una inscripción. Conserva el orden en que llegaron.
 */
public final class FinalStatusBatch {

	/** Más que los alumnos de cualquier cohorte real; un lote sin tope es una entrada sin límite. */
	public static final int MAX_ITEMS = 500;

	private final Map<UUID, FinalStatus> statuses;

	private FinalStatusBatch(Map<UUID, FinalStatus> statuses) {
		this.statuses = Collections.unmodifiableMap(statuses);
	}

	public static FinalStatusBatch of(List<Entry> entries) {
		if (entries == null || entries.isEmpty()) {
			throw invalid("El lote no trae ninguna condición final.", Map.of());
		}
		if (entries.size() > MAX_ITEMS) {
			throw invalid("Un lote trae hasta " + MAX_ITEMS + " condiciones finales; este trae " + entries.size() + ".",
					Map.of("max", MAX_ITEMS));
		}
		Map<UUID, FinalStatus> statuses = new LinkedHashMap<>();
		for (int index = 0; index < entries.size(); index++) {
			Entry entry = entries.get(index);
			if (entry == null || entry.enrollmentId() == null || entry.status() == null) {
				throw invalid("Al ítem " + index + " le falta la inscripción o la condición.", Map.of("index", index));
			}
			if (statuses.putIfAbsent(entry.enrollmentId(), entry.status()) != null) {
				throw invalid("La inscripción " + entry.enrollmentId() + " está dos veces en el lote.",
						Map.of("index", index, "enrollmentId", entry.enrollmentId()));
			}
		}
		return new FinalStatusBatch(statuses);
	}

	/** Inscripción y condición, en el orden del lote. */
	public Map<UUID, FinalStatus> statuses() {
		return statuses;
	}

	private static ProblemException invalid(String detail, Map<String, Object> properties) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail, properties);
	}

	public record Entry(UUID enrollmentId, FinalStatus status) {
	}
}
