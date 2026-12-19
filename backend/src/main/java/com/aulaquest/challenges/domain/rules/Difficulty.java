package com.aulaquest.challenges.domain.rules;

/**
 * La dificultad de un desafío ({@code ec/shared/domain/enums/ChallengeDifficulty.java:8-12}). Elige la
 * XP de {@code PAR-01}: {@code easy}, {@code medium} o {@code hard}
 * ({@code ec/attempts/service/AttemptRewardRules.java:169-171}).
 */
public enum Difficulty {
	BASIC("easy"),
	MEDIUM("medium"),
	ADVANCED("hard");

	private final String xpKey;

	Difficulty(String xpKey) {
		this.xpKey = xpKey;
	}

	/** La clave de este nivel en el objeto de {@code PAR-01}. */
	public String xpKey() {
		return xpKey;
	}
}
