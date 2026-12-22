package com.aulaquest.grading.domain.rules;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import com.aulaquest.grading.spi.GradingProfile;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * Lo que manda el worker al pedir trabajo ({@code grading/plan.md}, "API del worker"): quién es, hasta 100 caracteres
 * {@code [A-Za-z0-9._-]}, y de qué perfiles corre, de 1 a 10 claves conocidas sin repetir. Fuera de eso, 400.
 */
public final class ClaimLimits {

	public static final int MAX_WORKER_ID = 100;
	public static final int MAX_PROFILES = 10;

	private ClaimLimits() {
	}

	public record CheckedClaim(String workerId, Set<GradingProfile> profiles) {
	}

	public static CheckedClaim check(String workerId, List<String> profiles) {
		if (workerId == null || workerId.isEmpty() || workerId.length() > MAX_WORKER_ID
				|| !Texts.onlyAscii(workerId, "._-")) {
			throw invalid("El workerId tiene de 1 a " + MAX_WORKER_ID + " letras, dígitos, ., _ o -.");
		}
		if (profiles == null || profiles.isEmpty() || profiles.size() > MAX_PROFILES) {
			throw invalid("Se piden de 1 a " + MAX_PROFILES + " perfiles.");
		}
		Set<GradingProfile> checked = EnumSet.noneOf(GradingProfile.class);
		for (String key : profiles) {
			GradingProfile profile = GradingProfile.byKey(key)
					.orElseThrow(() -> invalid("Hay un perfil desconocido."));
			if (!checked.add(profile)) {
				throw invalid("El perfil " + profile.key() + " está repetido.");
			}
		}
		return new CheckedClaim(workerId, Set.copyOf(checked));
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}
}
