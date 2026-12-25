package com.aulaquest.identity.domain;

import java.time.Instant;
import java.util.Optional;

/**
 * Si a una persona le falta aceptar y si ya venció el plazo. Lo que le falta son las versiones posteriores a la última
 * que aceptó: se le muestra la más nueva, y vale la fecha más cercana de todas ellas, así que publicar otra no perdona
 * la anterior.
 */
public final class TermsRule {

	/**
	 * @param version la que tiene que aceptar, siempre la última
	 * @param requiredFrom desde cuándo es obligatorio
	 * @param blocking si ya no puede usar nada más hasta aceptar
	 */
	public record Pending(int version, Instant requiredFrom, boolean blocking) {
	}

	private TermsRule() {
	}

	/**
	 * @param latestMissing la versión más nueva que le falta, o {@code null} si no le falta ninguna
	 * @param nearestRequiredFrom la fecha más cercana de las que le faltan
	 * @param enforced si la instalación exige aceptar; si no, lo que falta se dice pero no frena
	 */
	public static Optional<Pending> pending(Integer latestMissing, Instant nearestRequiredFrom, boolean enforced,
			Instant now) {
		if (latestMissing == null) {
			return Optional.empty();
		}
		return Optional.of(new Pending(latestMissing, nearestRequiredFrom,
				enforced && !now.isBefore(nearestRequiredFrom)));
	}
}
