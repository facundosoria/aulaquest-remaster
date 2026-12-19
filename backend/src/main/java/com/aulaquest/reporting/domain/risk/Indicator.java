package com.aulaquest.reporting.domain.risk;

/** Lo que se mide de una cohorte para avisar con una alerta. Los nombres son los del sistema viejo. */
public enum Indicator {
	/** Fallados sobre resueltos de toda la cohorte, en porcentaje. */
	FAILURE_RATE(true, "Tasa de fallos"),
	/** Los días sin actividad del alumno que hace más que no hace nada, entre los que tuvieron alguna. */
	INACTIVITY_DAYS(false, "Días sin actividad"),
	/** Alumnos en rojo, en porcentaje. */
	HIGH_RISK_STUDENTS_RATE(true, "Alumnos en riesgo alto"),
	/** Alumnos sin ningún intento, en porcentaje. */
	DROPOUT_RATE(true, "Abandono");

	private final boolean percentage;
	private final String label;

	Indicator(boolean percentage, String label) {
		this.percentage = percentage;
		this.label = label;
	}

	/** Si es un porcentaje: sus límites van de 0 a 100. */
	public boolean percentage() {
		return percentage;
	}

	/** Cómo se lo nombra en el detalle de una alerta. */
	public String label() {
		return label;
	}
}
