package com.aulaquest.chat.domain.rules;

import java.util.Locale;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * Los topes de todo lo que entra al chat fuera del texto del mensaje ({@link MessageText}), contados en caracteres
 * (puntos de código, como {@code varchar(n)} en PostgreSQL): el id propio de un mensaje, hasta 80
 * ({@code services/notifications/notificaciones/src/main/resources/db/migration/V20__create_chat_core_schema.sql:94}),
 * y el motivo de ocultar, el comentario de un reporte y las notas de su resolución, hasta 500.
 *
 * <p>El id propio es un identificador, no un texto: solo letras ASCII, dígitos y {@code - _ . :} (lo que mandan
 * un UUID, un ULID o un contador). Es la lista de lo permitido; el viejo no restringía los caracteres.
 * Motivo, comentario y notas se recortan antes de contar y de guardar, y no llevan el carácter {@code NUL} (que
 * PostgreSQL no guarda) ni ningún otro de control salvo el salto de línea.
 */
public final class ChatLimits {

	public static final int MAX_CLIENT_MESSAGE_ID = 80;
	public static final int MAX_REASON = 500;
	public static final int MAX_COMMENT = 500;
	public static final int MAX_NOTES = 500;

	private ChatLimits() {
	}

	/** El id propio de un mensaje: de 1 a 80 caracteres de la lista; vacío o ausente es sin id ({@code null}). */
	public static String clientMessageId(String raw) {
		if (raw == null || raw.isEmpty()) {
			return null;
		}
		if (raw.length() > MAX_CLIENT_MESSAGE_ID) {
			throw invalid("El identificador tiene como mucho " + MAX_CLIENT_MESSAGE_ID + " caracteres.");
		}
		for (int i = 0; i < raw.length(); i++) {
			char c = raw.charAt(i);
			boolean allowed = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
					|| c == '-' || c == '_' || c == '.' || c == ':';
			if (!allowed) {
				throw invalid("El identificador solo lleva letras, números y - _ . :");
			}
		}
		return raw;
	}

	/** El motivo de ocultar un mensaje: de 1 a 500, recortado. */
	public static String reason(String raw) {
		return required(raw, "El motivo", MAX_REASON);
	}

	/** Las notas con que se resuelve o descarta un reporte: de 1 a 500, recortadas. */
	public static String notes(String raw) {
		return required(raw, "Las notas", MAX_NOTES);
	}

	/** El comentario de un reporte: hasta 500, recortado; vacío es sin comentario ({@code null}). */
	public static String comment(String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		return checked(raw, "El comentario", MAX_COMMENT);
	}

	private static String required(String raw, String what, int max) {
		if (raw == null || raw.isBlank()) {
			throw invalid("Hay que escribir " + what.toLowerCase(Locale.ROOT) + ".");
		}
		return checked(raw, what, max);
	}

	private static String checked(String raw, String what, int max) {
		String text = raw.strip();
		if (text.codePointCount(0, text.length()) > max) {
			throw invalid(what + " tiene como mucho " + max + " caracteres.");
		}
		boolean control = text.codePoints().anyMatch(p -> Character.isISOControl(p) && p != '\n');
		if (control) {
			throw invalid(what + " tiene un carácter que no se acepta.");
		}
		return text;
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}
}
