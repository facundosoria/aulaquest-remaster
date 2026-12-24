package com.aulaquest.chat.domain.port;

import java.util.UUID;

/** Como {@link UnreadableMessages}, para los textos de un reporte: a la misma línea de log y a la misma métrica. */
public interface UnreadableTexts {

	/** @param column la columna del reporte que no se pudo leer */
	void add(UUID reportId, String column, UnreadableMessages.Reason reason, String keyId);
}
