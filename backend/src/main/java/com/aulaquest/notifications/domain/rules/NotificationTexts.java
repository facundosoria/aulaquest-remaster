package com.aulaquest.notifications.domain.rules;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * El título y el cuerpo de cada aviso, a partir de los datos que pide {@code notifications} a los módulos dueños.
 * Es texto plano: lo que viene en un dato (un título con {@code <script>}) queda como texto, sin escapar, y el
 * cliente lo muestra como texto (el contrato de la API lo dice).
 *
 * <p>Todo dato se corta para que el total entre en la columna: 120 el título y 500 el cuerpo, contados en
 * caracteres (puntos de código, como cuenta {@code varchar(n)} en PostgreSQL: un emoji o una sílaba hangul es uno
 * y no dos unidades de UTF-16). Cuando los datos no entran, el espacio se reparte parejo entre los que no entran y
 * el que sobra de uno lo aprovecha otro: un nombre corto no pierde nada. Lo que se corta termina en "…", que
 * cuenta como un carácter. Los topes de lo que entra (desafío de 100, cohorte de 200, publicación de 255, motivo de
 * 500) los prueba {@code NotificationTextsTest} en su largo máximo.
 *
 * <p>El viejo cortaba el título en 100 y el cuerpo en 512
 * ({@code services/notifications/.../notifications/model/UserNotification.java:90} y {@code :100}); acá son 120 y
 * 500 (decisión en {@code docs/specs/notifications/plan.md}).
 */
public final class NotificationTexts {

	public static final int MAX_TITLE = 120;
	public static final int MAX_BODY = 500;
	public static final String ELLIPSIS = "…";

	private NotificationTexts() {
	}

	/** El título y el cuerpo de un aviso, ya del largo que entra en la tabla. */
	public record Text(String title, String body) {
	}

	public static Text challengePublished(String cohortName, String challengeTitle) {
		return new Text(
				compose(MAX_TITLE, "Nuevo desafío en ", data(cohortName), ": ", data(challengeTitle)),
				compose(MAX_BODY, "Se publicó el desafío «", data(challengeTitle), "» en ", data(cohortName), "."));
	}

	/** Sin la nota: la nota se ve en la pantalla del intento, con las reglas de {@code challenges}. */
	public static Text attemptGraded(int number, String challengeTitle) {
		return new Text(
				compose(MAX_TITLE, "Tu intento " + number + " de ", data(challengeTitle), " ya está corregido"),
				compose(MAX_BODY, "Ya podés ver cómo te fue en el intento " + number + " del desafío «",
						data(challengeTitle), "»."));
	}

	/** Sin las notas, el motivo ni quién fue: se leen en el historial del intento, con las reglas de {@code challenges}. */
	public static Text attemptCorrected(boolean annulled, String challengeTitle) {
		if (annulled) {
			return new Text(
					compose(MAX_TITLE, "Anularon tu intento de ", data(challengeTitle)),
					compose(MAX_BODY, "Se anuló un intento tuyo del desafío «", data(challengeTitle),
							"». Entrá al intento para ver el motivo y la fecha."));
		}
		return new Text(
				compose(MAX_TITLE, "Cambió tu nota en ", data(challengeTitle)),
				compose(MAX_BODY, "Se corrigió la nota de un intento tuyo del desafío «", data(challengeTitle),
						"». Entrá al intento para ver la nota anterior, la nueva, el motivo y la fecha."));
	}

	/**
	 * Un ajuste de monedas. {@code COINS_GRANTED} y {@code COINS_REMOVED} dicen el monto sin signo (el tipo dice si
	 * suma o resta); {@code COINS_GRANT_VOIDED} lo dice con el signo con que se movió el saldo, porque anular un
	 * crédito resta y anular un débito suma. El monto puede traer decimales y se muestra como decimal.
	 */
	public static Text coins(NotificationKind kind, BigDecimal amount, String cohortName) {
		return switch (kind) {
			case COINS_GRANTED -> new Text(
					compose(MAX_TITLE, "Recibiste " + coins(amount.abs()) + " en ", data(cohortName)),
					compose(MAX_BODY, "Un ajuste manual sumó " + coins(amount.abs()) + " a tu cuenta de ",
							data(cohortName), "."));
			case COINS_REMOVED -> new Text(
					compose(MAX_TITLE, "Te quitaron " + coins(amount.abs()) + " en ", data(cohortName)),
					compose(MAX_BODY, "Un ajuste manual descontó " + coins(amount.abs()) + " de tu cuenta de ",
							data(cohortName), "."));
			case COINS_GRANT_VOIDED -> new Text(
					compose(MAX_TITLE, "Se anuló un ajuste de monedas en ", data(cohortName)),
					compose(MAX_BODY, "Se anuló un ajuste manual: tu saldo en ", data(cohortName), " cambió en "
							+ signed(amount) + " monedas."));
			default -> throw new IllegalArgumentException(kind + " no es un aviso de monedas.");
		};
	}

	/** Sin la fecha ni el resumen: los dicen los datos propios y la pantalla de los términos. */
	public static Text termsPublished() {
		return new Text("Hay términos nuevos para aceptar",
				"Se publicó una versión nueva de los términos. Entrá a leerlos y aceptarlos: pasado el plazo, hace falta "
						+ "para seguir usando la plataforma.");
	}

	public static Text answerPosted(String postTitle) {
		return new Text(
				compose(MAX_TITLE, "Respondieron tu pregunta «", data(postTitle), "»"),
				compose(MAX_BODY, "Hay una respuesta nueva a tu pregunta «", data(postTitle), "»."));
	}

	/** Lo comentado es la publicación o una respuesta; un comentario no se comenta. */
	public static Text commentPosted(ContentTarget target, String postTitle) {
		return switch (target) {
			case POST -> new Text(
					compose(MAX_TITLE, "Comentaron tu pregunta «", data(postTitle), "»"),
					compose(MAX_BODY, "Hay un comentario nuevo en tu pregunta «", data(postTitle), "»."));
			case ANSWER -> new Text(
					compose(MAX_TITLE, "Comentaron tu respuesta en «", data(postTitle), "»"),
					compose(MAX_BODY, "Hay un comentario nuevo en tu respuesta a «", data(postTitle), "»."));
			case COMMENT -> throw new IllegalArgumentException("Un comentario no se comenta.");
		};
	}

	public static Text answerAccepted(String postTitle) {
		return new Text(
				compose(MAX_TITLE, "Aceptaron tu respuesta en «", data(postTitle), "»"),
				compose(MAX_BODY, "Quien preguntó marcó tu respuesta como la que resolvió «", data(postTitle), "»."));
	}

	/** El sello docente cae en una publicación o en una respuesta. */
	public static Text contentValidated(ContentTarget target, String postTitle) {
		return switch (target) {
			case POST -> new Text(
					compose(MAX_TITLE, "Un docente validó tu pregunta «", data(postTitle), "»"),
					compose(MAX_BODY, "Un docente le dio el sello de validación a tu pregunta «", data(postTitle), "»."));
			case ANSWER -> new Text(
					compose(MAX_TITLE, "Un docente validó tu respuesta en «", data(postTitle), "»"),
					compose(MAX_BODY, "Un docente le dio el sello de validación a tu respuesta en «", data(postTitle),
							"»."));
			case COMMENT -> throw new IllegalArgumentException("Un comentario no se valida.");
		};
	}

	/** El motivo es lo que escribió el moderador (hasta 500): lo que no entra se corta. */
	public static Text contentHidden(ContentTarget target, String postTitle, String reason) {
		return switch (target) {
			case POST -> hidden("Ocultaron tu pregunta «", postTitle, reason);
			case ANSWER -> hidden("Ocultaron tu respuesta en «", postTitle, reason);
			case COMMENT -> hidden("Ocultaron tu comentario en «", postTitle, reason);
		};
	}

	public static Text reportCreated(String cohortName) {
		return new Text(
				compose(MAX_TITLE, "Hay un reporte nuevo en la comunidad de ", data(cohortName)),
				compose(MAX_BODY, "Alguien reportó algo en la comunidad de ", data(cohortName),
						". Está entre los reportes pendientes."));
	}

	public static Text reportResolved(boolean dismissed, String postTitle) {
		return new Text(
				compose(MAX_TITLE, "Revisaron tu reporte en «", data(postTitle), "»"),
				compose(MAX_BODY, dismissed ? "Un moderador revisó tu reporte en «" : "Un moderador atendió tu reporte en «",
						data(postTitle), dismissed ? "» y lo descartó." : "»."));
	}

	private static Text hidden(String start, String postTitle, String reason) {
		return new Text(
				compose(MAX_TITLE, start, data(postTitle), "»"),
				compose(MAX_BODY, start, data(postTitle), "». Motivo: ", data(reason)));
	}

	/** "1 moneda" o "50 monedas", con decimales solo si los tiene. */
	private static String coins(BigDecimal amount) {
		String plain = plain(amount);
		return plain + (plain.equals("1") ? " moneda" : " monedas");
	}

	private static String signed(BigDecimal amount) {
		return (amount.signum() > 0 ? "+" : "") + plain(amount);
	}

	private static String plain(BigDecimal amount) {
		return amount.signum() == 0 ? "0" : amount.stripTrailingZeros().toPlainString();
	}

	private record Data(String value) {
	}

	private static Data data(String value) {
		return new Data(value == null ? "" : value.replace("\u0000", ""));
	}

	/**
	 * Arma el texto con las partes dadas: un {@code String} es texto fijo y un {@link Data} es un dato que se
	 * corta si el total no entra en {@code max}.
	 */
	private static String compose(int max, Object... parts) {
		int fixed = 0;
		List<Integer> dataLengths = new ArrayList<>();
		for (Object part : parts) {
			if (part instanceof Data data) {
				dataLengths.add(length(data.value()));
			} else {
				fixed += length((String) part);
			}
		}
		int budget = max - fixed;
		if (budget < 0) {
			throw new IllegalStateException("El texto fijo de un aviso no entra en " + max + " caracteres.");
		}
		int[] allowed = share(budget, dataLengths);
		StringBuilder text = new StringBuilder();
		int next = 0;
		for (Object part : parts) {
			text.append(part instanceof Data data ? cut(data.value(), allowed[next++]) : (String) part);
		}
		return text.toString();
	}

	/** Cuánto le toca a cada dato: el que entra queda entero y el resto se reparte parejo. */
	private static int[] share(int budget, List<Integer> lengths) {
		int[] allowed = new int[lengths.size()];
		List<Integer> ascending = new ArrayList<>();
		for (int i = 0; i < lengths.size(); i++) {
			ascending.add(i);
		}
		ascending.sort(Comparator.comparing(lengths::get));
		int left = budget;
		int remaining = lengths.size();
		for (int index : ascending) {
			allowed[index] = Math.min(lengths.get(index), left / remaining);
			left -= allowed[index];
			remaining--;
		}
		return allowed;
	}

	/** Lo que entra en {@code allowed} caracteres; si no entra entero, termina en "…" dentro de ese tope. */
	private static String cut(String value, int allowed) {
		if (length(value) <= allowed) {
			return value;
		}
		if (allowed <= 0) {
			return "";
		}
		int end = value.offsetByCodePoints(0, allowed - 1);
		return value.substring(0, end).stripTrailing() + ELLIPSIS;
	}

	private static int length(String text) {
		return text.codePointCount(0, text.length());
	}
}
