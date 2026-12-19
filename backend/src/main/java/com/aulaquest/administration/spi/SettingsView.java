package com.aulaquest.administration.spi;

/**
 * Lo que los demás módulos necesitan para mostrar fechas, números y reportes como los quiere la
 * organización. El logo y el favicon no van: son del front.
 *
 * @param language {@code es}, {@code en} o {@code pt} ({@code SYS-01})
 * @param timeZone zona IANA ({@code SYS-02})
 * @param dateTimeFormat patrón de {@code DateTimeFormatter} ({@code SYS-03})
 * @param numberLocale etiqueta como {@code es-AR} ({@code SYS-04})
 * @param defaultChart {@code donut}, {@code bar}, {@code bar-horizontal} o {@code table} ({@code SYS-09})
 */
public record SettingsView(String language, String timeZone, String dateTimeFormat, String numberLocale,
		ReportLimits reportLimits, String defaultChart) {

	/** Días del período de un reporte ({@code SYS-05}). */
	public record ReportLimits(int minDays, int defaultDays, int maxDays) {
	}
}
