package com.aulaquest.practical.domain;

/** Para qué se corre la solución. */
public enum ReferenceRunPurpose {
	/** Para publicar: dos corridas, y una tercera si la imagen cambió entre ellas. */
	PUBLISH(3),
	/** Para comparar entregas: una corrida, y otra si no aprueba. */
	CONTROL(2);

	private final int maxRounds;

	ReferenceRunPurpose(int maxRounds) {
		this.maxRounds = maxRounds;
	}

	int maxRounds() {
		return maxRounds;
	}
}
