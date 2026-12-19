package com.aulaquest.reporting.domain.alert;

/** Una alerta está abierta mientras el indicador sigue fuera de rango y nadie la cerró a mano. */
public enum AlertStatus {
	ACTIVE,
	RESOLVED
}
