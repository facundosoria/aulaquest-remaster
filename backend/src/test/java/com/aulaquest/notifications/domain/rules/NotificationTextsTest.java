package com.aulaquest.notifications.domain.rules;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Supplier;

import com.aulaquest.notifications.domain.rules.NotificationTexts.Text;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * La parte pura de los criterios 14 y 15: el texto de cada aviso entra en 120 y 500 caracteres con el dato más
 * largo que puede llegar, y lo que viene en un dato queda como texto.
 */
class NotificationTextsTest {

	private static final String COHORT_200 = "C".repeat(200);
	private static final String CHALLENGE_200 = "D".repeat(200);
	private static final String POST_255 = "P".repeat(255);
	private static final String REASON_500 = "R".repeat(500);

	@Test
	void los_textos_de_los_ejemplos_de_la_spec() {
		Text published = NotificationTexts.challengePublished("Álgebra 2027", "Matrices");
		assertThat(published.title()).isEqualTo("Nuevo desafío en Álgebra 2027: Matrices");
		assertThat(published.body()).isEqualTo("Se publicó el desafío «Matrices» en Álgebra 2027.");
		assertThat(NotificationTexts.attemptGraded(2, "Matrices").title())
				.isEqualTo("Tu intento 2 de Matrices ya está corregido");
		assertThat(NotificationTexts.answerPosted("Cómo invierto una matriz").title())
				.isEqualTo("Respondieron tu pregunta «Cómo invierto una matriz»");
		assertThat(NotificationTexts.commentPosted(ContentTarget.ANSWER, "Matrices").title())
				.isEqualTo("Comentaron tu respuesta en «Matrices»");
		assertThat(NotificationTexts.commentPosted(ContentTarget.POST, "Matrices").title())
				.isEqualTo("Comentaron tu pregunta «Matrices»");
		assertThat(NotificationTexts.answerAccepted("Matrices").title()).isEqualTo("Aceptaron tu respuesta en «Matrices»");
		assertThat(NotificationTexts.contentValidated(ContentTarget.ANSWER, "Matrices").title())
				.isEqualTo("Un docente validó tu respuesta en «Matrices»");
		Text hidden = NotificationTexts.contentHidden(ContentTarget.COMMENT, "Matrices", "Spam");
		assertThat(hidden.title()).isEqualTo("Ocultaron tu comentario en «Matrices»");
		assertThat(hidden.body()).isEqualTo("Ocultaron tu comentario en «Matrices». Motivo: Spam");
		assertThat(NotificationTexts.reportCreated("Álgebra 2027").title())
				.isEqualTo("Hay un reporte nuevo en la comunidad de Álgebra 2027");
		assertThat(NotificationTexts.reportResolved(false, "Matrices").title())
				.isEqualTo("Revisaron tu reporte en «Matrices»");
		assertThat(NotificationTexts.reportResolved(true, "Matrices").body()).endsWith("y lo descartó.");
	}

	@Test
	void un_titulo_de_desafio_de_200_y_una_cohorte_de_200_entran_en_120_cortados_con_puntos_suspensivos() {
		Text text = NotificationTexts.challengePublished(COHORT_200, CHALLENGE_200);

		assertThat(length(text.title())).isEqualTo(NotificationTexts.MAX_TITLE);
		assertThat(text.title()).startsWith("Nuevo desafío en C").contains("…: D").endsWith("…");
		assertThat(length(text.body())).isLessThanOrEqualTo(NotificationTexts.MAX_BODY);
		assertThat(text.body()).contains("«DDD").contains("CCC");
	}

	@Test
	void un_dato_corto_no_pierde_nada_cuando_el_otro_se_corta() {
		Text text = NotificationTexts.challengePublished("Álgebra 2027", CHALLENGE_200);

		assertThat(text.title()).startsWith("Nuevo desafío en Álgebra 2027: D").endsWith("…");
		assertThat(length(text.title())).isEqualTo(NotificationTexts.MAX_TITLE);
	}

	@Test
	void el_borde_exacto_no_se_corta_y_uno_mas_si() {
		// "Nuevo desafío en " + ": " son 19 caracteres: quedan 101 para los dos datos.
		Text justFits = NotificationTexts.challengePublished("C".repeat(50), "D".repeat(51));
		Text oneMore = NotificationTexts.challengePublished("C".repeat(50), "D".repeat(52));

		assertThat(justFits.title()).doesNotContain("…").hasSize(120);
		assertThat(oneMore.title()).contains("…");
		assertThat(length(oneMore.title())).isEqualTo(120);
	}

	@Test
	void una_publicacion_de_255_y_un_motivo_de_500_entran_en_500() {
		Text text = NotificationTexts.contentHidden(ContentTarget.ANSWER, POST_255, REASON_500);

		assertThat(length(text.title())).isLessThanOrEqualTo(NotificationTexts.MAX_TITLE);
		assertThat(length(text.body())).isEqualTo(NotificationTexts.MAX_BODY);
		assertThat(text.body()).startsWith("Ocultaron tu respuesta en «P").contains("». Motivo: R").endsWith("…");
		// El motivo también se muestra cuando la publicación es larga: no se lo come entero.
		assertThat(text.body().chars().filter(c -> c == 'R').count()).isGreaterThan(100);
	}

	@Test
	void hangul_y_emojis_cuentan_como_un_caracter_y_no_se_parten() {
		for (String unit : List.of("한", "😀")) {
			Text text = NotificationTexts.challengePublished(unit.repeat(200), unit.repeat(200));
			Text hidden = NotificationTexts.contentHidden(ContentTarget.POST, unit.repeat(255), unit.repeat(500));

			for (String value : List.of(text.title(), hidden.title(), hidden.body())) {
				assertThat(value).as("un texto con %s", unit).contains("…");
				assertThat(new String(value.getBytes(StandardCharsets.UTF_16LE), StandardCharsets.UTF_16LE))
						.as("sin mitades de un par sustituto").isEqualTo(value);
			}
			assertThat(length(text.title())).isEqualTo(NotificationTexts.MAX_TITLE);
			assertThat(length(text.body())).isLessThanOrEqualTo(NotificationTexts.MAX_BODY);
			assertThat(length(hidden.title())).isLessThanOrEqualTo(NotificationTexts.MAX_TITLE);
			assertThat(length(hidden.body())).isEqualTo(NotificationTexts.MAX_BODY);
		}
		// Un emoji son dos unidades de UTF-16 y un carácter: 80 más los 34 fijos son 114 y entran en 120 sin cortarse.
		Text emojis = NotificationTexts.attemptGraded(1, "😀".repeat(80));
		assertThat(emojis.title()).doesNotContain("…").contains("😀".repeat(80));
		assertThat(emojis.title().length()).isGreaterThan(NotificationTexts.MAX_TITLE);
	}

	@Test
	void el_html_de_un_dato_queda_como_texto_sin_escapar() {
		Text text = NotificationTexts.challengePublished("<b>Álgebra</b>", "<script>alert(1)</script>");

		assertThat(text.title()).isEqualTo("Nuevo desafío en <b>Álgebra</b>: <script>alert(1)</script>");
		assertThat(text.body()).contains("«<script>alert(1)</script>»").doesNotContain("&lt;").doesNotContain("&amp;");
		assertThat(NotificationTexts.contentHidden(ContentTarget.POST, "a & b", "<img src=x>").body())
				.contains("a & b").endsWith("<img src=x>");
	}

	@Test
	void un_dato_nulo_o_con_nul_no_rompe_el_texto() {
		assertThat(NotificationTexts.challengePublished(null, "Mat\u0000rices").title())
				.isEqualTo("Nuevo desafío en : Matrices");
	}

	@Test
	void con_el_dato_mas_largo_de_cada_aviso_todo_entra() {
		List<Supplier<Text>> worst = List.of(
				() -> NotificationTexts.challengePublished(COHORT_200, CHALLENGE_200),
				() -> NotificationTexts.attemptGraded(Integer.MAX_VALUE, CHALLENGE_200),
				() -> NotificationTexts.coins(NotificationKind.COINS_GRANTED, new BigDecimal("-9999999999.99"), COHORT_200),
				() -> NotificationTexts.coins(NotificationKind.COINS_REMOVED, new BigDecimal("-9999999999.99"), COHORT_200),
				() -> NotificationTexts.coins(NotificationKind.COINS_GRANT_VOIDED, new BigDecimal("-9999999999.99"),
						COHORT_200),
				() -> NotificationTexts.answerPosted(POST_255),
				() -> NotificationTexts.commentPosted(ContentTarget.ANSWER, POST_255),
				() -> NotificationTexts.commentPosted(ContentTarget.POST, POST_255),
				() -> NotificationTexts.answerAccepted(POST_255),
				() -> NotificationTexts.contentValidated(ContentTarget.ANSWER, POST_255),
				() -> NotificationTexts.contentValidated(ContentTarget.POST, POST_255),
				() -> NotificationTexts.contentHidden(ContentTarget.POST, POST_255, REASON_500),
				() -> NotificationTexts.contentHidden(ContentTarget.ANSWER, POST_255, REASON_500),
				() -> NotificationTexts.contentHidden(ContentTarget.COMMENT, POST_255, REASON_500),
				() -> NotificationTexts.reportCreated(COHORT_200),
				() -> NotificationTexts.reportResolved(true, POST_255),
				() -> NotificationTexts.reportResolved(false, POST_255));

		for (Supplier<Text> text : worst) {
			Text built = text.get();
			assertThat(length(built.title())).isBetween(1, NotificationTexts.MAX_TITLE);
			assertThat(length(built.body())).isBetween(1, NotificationTexts.MAX_BODY);
		}
	}

	@Test
	void las_monedas_se_muestran_como_decimal_y_con_el_signo_que_corresponde() {
		assertThat(NotificationTexts.coins(NotificationKind.COINS_GRANTED, new BigDecimal("50.00"), "Álgebra").title())
				.isEqualTo("Recibiste 50 monedas en Álgebra");
		assertThat(NotificationTexts.coins(NotificationKind.COINS_GRANTED, BigDecimal.ONE, "Álgebra").title())
				.isEqualTo("Recibiste 1 moneda en Álgebra");
		assertThat(NotificationTexts.coins(NotificationKind.COINS_GRANTED, new BigDecimal("12.50"), "Álgebra").title())
				.isEqualTo("Recibiste 12.5 monedas en Álgebra");
		assertThat(NotificationTexts.coins(NotificationKind.COINS_REMOVED, new BigDecimal("-50.00"), "Álgebra").title())
				.isEqualTo("Te quitaron 50 monedas en Álgebra");
		assertThat(NotificationTexts.coins(NotificationKind.COINS_GRANT_VOIDED, new BigDecimal("-50.00"), "Álgebra")
				.body()).contains("cambió en -50 monedas");
		assertThat(NotificationTexts.coins(NotificationKind.COINS_GRANT_VOIDED, new BigDecimal("25.00"), "Álgebra")
				.body()).contains("cambió en +25 monedas");
		assertThat(NotificationTexts.coins(NotificationKind.COINS_GRANTED, new BigDecimal("0.00"), "Álgebra").title())
				.isEqualTo("Recibiste 0 monedas en Álgebra");
	}

	@Test
	void un_tipo_que_no_va_con_ese_texto_es_un_error_de_programacion() {
		assertThatThrownBy(() -> NotificationTexts.coins(NotificationKind.ATTEMPT_GRADED, BigDecimal.TEN, "x"))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> NotificationTexts.commentPosted(ContentTarget.COMMENT, "x"))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> NotificationTexts.contentValidated(ContentTarget.COMMENT, "x"))
				.isInstanceOf(IllegalArgumentException.class);
	}

	private static int length(String text) {
		return text.codePointCount(0, text.length());
	}
}
