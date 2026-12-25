package com.aulaquest.notifications.domain.rules;

/**
 * Los avisos que acepta la campana: la lista cerrada. Cada uno sabe su categoría y a qué pantalla lleva; el
 * texto sale de {@link NotificationTexts} y el enlace de {@link NotificationLinks}. El nombre se guarda en una
 * columna de 40 y no se renombra: es parte del único de la tabla.
 */
public enum NotificationKind {
	CHALLENGE_PUBLISHED(NotificationCategory.CHALLENGES, LinkTarget.CHALLENGE),
	ATTEMPT_GRADED(NotificationCategory.CHALLENGES, LinkTarget.ATTEMPT),
	ATTEMPT_CORRECTED(NotificationCategory.CHALLENGES, LinkTarget.ATTEMPT),
	COINS_GRANTED(NotificationCategory.COINS, LinkTarget.COINS_ACCOUNT),
	COINS_REMOVED(NotificationCategory.COINS, LinkTarget.COINS_ACCOUNT),
	COINS_GRANT_VOIDED(NotificationCategory.COINS, LinkTarget.COINS_ACCOUNT),
	COMMUNITY_ANSWER(NotificationCategory.COMMUNITY, LinkTarget.POST),
	COMMUNITY_COMMENT(NotificationCategory.COMMUNITY, LinkTarget.POST),
	COMMUNITY_ANSWER_ACCEPTED(NotificationCategory.COMMUNITY, LinkTarget.POST),
	COMMUNITY_VALIDATED(NotificationCategory.COMMUNITY, LinkTarget.POST),
	COMMUNITY_HIDDEN(NotificationCategory.COMMUNITY, LinkTarget.POST),
	COMMUNITY_REPORT(NotificationCategory.COMMUNITY, LinkTarget.REPORTS),
	COMMUNITY_REPORT_RESOLVED(NotificationCategory.COMMUNITY, LinkTarget.POST),
	TERMS_PUBLISHED(NotificationCategory.ACCOUNT, LinkTarget.TERMS);

	/** Lo que entra en la columna {@code kind}. */
	public static final int MAX_NAME = 40;

	private final NotificationCategory category;
	private final LinkTarget link;

	NotificationKind(NotificationCategory category, LinkTarget link) {
		this.category = category;
		this.link = link;
	}

	public NotificationCategory category() {
		return category;
	}

	/** A qué pantalla lleva el aviso. */
	public LinkTarget link() {
		return link;
	}
}
