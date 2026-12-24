package com.aulaquest.courses.domain.rules;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/** Un orden nuevo nombra exactamente lo que hay, cada cosa una vez: ni de menos, ni de más, ni ajeno. */
public final class ContentOrder {

	private ContentOrder() {
	}

	public static void check(List<UUID> wanted, List<UUID> current) {
		// El largo primero: una lista enorme no llega a recorrerse.
		if (wanted == null || wanted.size() != current.size() || !new HashSet<>(wanted).containsAll(current)) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"El orden tiene que nombrar todo lo que hay, cada uno una sola vez. Volvé a cargar la lista.");
		}
	}
}
