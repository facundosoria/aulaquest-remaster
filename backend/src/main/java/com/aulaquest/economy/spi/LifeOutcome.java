package com.aulaquest.economy.spi;

/**
 * Cómo tiene que quedar la vida de un intento al corregir su nota o anularlo. {@code economy} mueve lo que falte
 * para llegar ahí, como mucho una.
 */
public enum LifeOutcome {
	/** Uno normal que la pierde: se le saca, si tiene una sin poner en juego. Solo desaprobado. */
	LOST,
	/** Uno normal que no la pierde: si la había perdido, se le devuelve, hasta el máximo. */
	NOT_LOST,
	/** Uno de recuperación que la devuelve, hasta el máximo. Solo aprobado, y sin monedas. */
	RECOVERED,
	/** Uno de recuperación que no la devuelve: si la había dado, se le saca, si tiene una libre. Solo desaprobado. */
	NOT_RECOVERED,
	UNTOUCHED
}
