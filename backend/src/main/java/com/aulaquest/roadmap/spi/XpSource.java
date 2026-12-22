package com.aulaquest.roadmap.spi;

/**
 * Quién acredita XP por {@code XpCredits}: la lista de lo permitido. Del viejo, la XP que llegaba de los cofres de
 * {@code market} ({@code services/roadmap/src/main/resources/db/migration/V110__xp_movement_market_chest_source.sql}).
 * Otro módulo que quiera acreditar suma su valor acá y en el {@code CHECK} de {@code roadmap_xp_credit.source}.
 */
public enum XpSource {
	/** El premio en XP de un cofre de {@code market}. */
	MARKET_CHEST
}
