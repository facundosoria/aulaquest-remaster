package com.aulaquest.community.domain.rules;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * Los topes de todo texto que entra a la comunidad, contados en caracteres (puntos de código, como cuenta
 * {@code varchar(n)} en PostgreSQL: un emoji o una sílaba hangul es uno). Del viejo
 * ({@code services/community/src/main/java/ar/edu/utn/frc/tup/p4/community/}, {@code com/}): título de la
 * publicación de 10 a 255, cuerpo de hasta 30.000 y con algo escrito ({@code posts/dtos/CreateQuestionRequest.java:20-29}),
 * respuesta de hasta 30.000 ({@code posts/dtos/CreateAnswerRequest.java:18}), comentario de hasta 1.000
 * ({@code posts/dtos/CreateCommentRequest.java:18}), foro de 1 a 150 con descripción de hasta 400
 * ({@code forums/dtos/CreateForumRequest.java:31-37}); un texto con algo escrito y sin NUL, que PostgreSQL no
 * guarda ({@code CreateQuestionRequest.java:25-26}). El motivo de una acción de moderación, la descripción de un
 * reporte y las notas de su resolución son de hasta 500 ({@code moderation/dtos/ModerationActionRequest.java:31},
 * {@code CreateReportRequest.java:33}, {@code ResolveReportRequest.java:22-32}).
 *
 * <p>Los títulos, las descripciones, los motivos y las notas se recortan antes de contar y de guardar; el cuerpo
 * de una publicación, respuesta o comentario se guarda como lo escribió el autor y se cuenta tal cual.
 */
public final class ContentLimits {

	public static final int MIN_POST_TITLE = 10;
	public static final int MAX_POST_TITLE = 255;
	public static final int MAX_BODY = 30_000;
	public static final int MAX_COMMENT = 1_000;
	public static final int MAX_FORUM_TITLE = 150;
	public static final int MAX_FORUM_DESCRIPTION = 400;
	public static final int MAX_REASON = 500;
	public static final int MAX_NOTES = 500;
	public static final int MAX_REPORT_DESCRIPTION = 500;
	/** Los foros que se reordenan de una vez: todos los de la cohorte, que son hasta 50. */
	public static final int MAX_FORUMS = 50;
	/** Comentarios por publicación o por respuesta. */
	public static final int MAX_COMMENTS_PER_TARGET = 100;

	private ContentLimits() {
	}

	/** De 10 a 255, recortado. */
	public static String postTitle(String raw) {
		String title = required(raw, "El título");
		int length = length(title);
		if (length < MIN_POST_TITLE || length > MAX_POST_TITLE) {
			throw invalid("El título va de " + MIN_POST_TITLE + " a " + MAX_POST_TITLE + " caracteres.");
		}
		return title;
	}

	/** El cuerpo de una publicación o de una respuesta: con algo escrito y hasta 30.000, como lo escribió el autor. */
	public static String body(String raw) {
		return text(raw, "El cuerpo", MAX_BODY);
	}

	/** El comentario: con algo escrito y hasta 1.000, como lo escribió el autor. */
	public static String comment(String raw) {
		return text(raw, "El comentario", MAX_COMMENT);
	}

	/** De 1 a 150, recortado. */
	public static String forumTitle(String raw) {
		String title = required(raw, "El título");
		if (length(title) > MAX_FORUM_TITLE) {
			throw invalid("El título tiene como mucho " + MAX_FORUM_TITLE + " caracteres.");
		}
		return title;
	}

	/** Hasta 400, recortada; vacía es sin descripción ({@code null}). */
	public static String forumDescription(String raw) {
		return optional(raw, "La descripción", MAX_FORUM_DESCRIPTION);
	}

	/** El motivo obligatorio de ocultar, cerrar o bloquear: de 1 a 500, recortado. */
	public static String requiredReason(String raw) {
		String reason = required(raw, "El motivo");
		if (length(reason) > MAX_REASON) {
			throw invalid("El motivo tiene como mucho " + MAX_REASON + " caracteres.");
		}
		return reason;
	}

	/** El motivo que acompaña una acción que no lo pide: hasta 500, recortado; vacío es sin motivo ({@code null}). */
	public static String optionalReason(String raw) {
		return optional(raw, "El motivo", MAX_REASON);
	}

	/** La descripción de un reporte: hasta 500, recortada; vacía es sin descripción ({@code null}). */
	public static String reportDescription(String raw) {
		return optional(raw, "La descripción", MAX_REPORT_DESCRIPTION);
	}

	/** Las notas con que se resuelve un reporte: de 1 a 500, recortadas. */
	public static String notes(String raw) {
		String notes = required(raw, "Las notas");
		if (length(notes) > MAX_NOTES) {
			throw invalid("Las notas tienen como mucho " + MAX_NOTES + " caracteres.");
		}
		return notes;
	}

	/** Cuántos caracteres cuenta PostgreSQL. */
	public static int length(String text) {
		return text.codePointCount(0, text.length());
	}

	private static String text(String raw, String what, int max) {
		if (raw == null || raw.isBlank()) {
			throw invalid("Hay que escribir " + what.toLowerCase(java.util.Locale.ROOT) + ".");
		}
		noNul(raw, what);
		if (length(raw) > max) {
			throw invalid(what + " tiene como mucho " + max + " caracteres.");
		}
		return raw;
	}

	private static String required(String raw, String what) {
		if (raw == null || raw.isBlank()) {
			throw invalid("Hay que escribir " + what.toLowerCase(java.util.Locale.ROOT) + ".");
		}
		noNul(raw, what);
		return raw.strip();
	}

	private static String optional(String raw, String what, int max) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		noNul(raw, what);
		String stripped = raw.strip();
		if (length(stripped) > max) {
			throw invalid(what + " tiene como mucho " + max + " caracteres.");
		}
		return stripped;
	}

	private static void noNul(String raw, String what) {
		if (raw.indexOf('\0') >= 0) {
			throw invalid(what + " tiene un carácter que no se acepta.");
		}
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}
}
