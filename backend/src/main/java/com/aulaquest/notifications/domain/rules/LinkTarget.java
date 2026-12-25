package com.aulaquest.notifications.domain.rules;

/**
 * La lista cerrada de pantallas a las que un aviso puede llevar. Es lo único con lo que se arma un enlace
 * ({@link NotificationLinks}): ninguna dirección viene de un evento ni de un usuario.
 */
public enum LinkTarget {
	/** Un desafío de una cohorte. */
	CHALLENGE,
	/** Un intento. */
	ATTEMPT,
	/** La cuenta de monedas del alumno en una cohorte. */
	COINS_ACCOUNT,
	/** Una publicación de la comunidad de una cohorte. */
	POST,
	/** Los reportes de la comunidad de una cohorte, para el personal. */
	REPORTS,
	/** Los términos de la organización, para aceptarlos. */
	TERMS
}
