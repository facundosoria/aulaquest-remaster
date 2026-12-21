package com.aulaquest.market.domain.rules;

/** Un campo de la mecánica de una oferta, con el nombre que tiene en la API. */
public enum MechanicsField {
	USES("uses"),
	DURATION_MINUTES("durationMinutes"),
	MULTIPLIER("multiplier"),
	CHALLENGE_SCOPE("challengeScope"),
	USABLE_IN_EXAMS("usableInExams"),
	CONSUMPTION_RULE("consumptionRule"),
	LIVES_GRANTED("livesGranted");

	private final String apiName;

	MechanicsField(String apiName) {
		this.apiName = apiName;
	}

	public String apiName() {
		return apiName;
	}
}
