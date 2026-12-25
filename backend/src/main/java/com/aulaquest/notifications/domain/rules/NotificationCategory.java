package com.aulaquest.notifications.domain.rules;

/** De qué se trata un aviso. Las preferencias (spec siguiente) se van a elegir por categoría. */
public enum NotificationCategory {
	CHALLENGES,
	COINS,
	COMMUNITY,
	/** Lo de la propia cuenta. */
	ACCOUNT
}
