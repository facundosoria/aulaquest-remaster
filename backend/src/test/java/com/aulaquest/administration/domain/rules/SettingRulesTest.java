package com.aulaquest.administration.domain.rules;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static com.aulaquest.administration.domain.rules.SettingRules.DATE_TIME_FORMAT;
import static com.aulaquest.administration.domain.rules.SettingRules.DEFAULT_CHART;
import static com.aulaquest.administration.domain.rules.SettingRules.FAVICON;
import static com.aulaquest.administration.domain.rules.SettingRules.LANGUAGE;
import static com.aulaquest.administration.domain.rules.SettingRules.LOGO;
import static com.aulaquest.administration.domain.rules.SettingRules.NUMBER_LOCALE;
import static com.aulaquest.administration.domain.rules.SettingRules.REPORT_LIMITS;
import static com.aulaquest.administration.domain.rules.SettingRules.TIME_ZONE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Cada ajuste de la organización, con el caso que pasa y el que no. Sin Spring ni base. */
class SettingRulesTest {

	static final byte[] PNG = bytes(0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 13, 'I', 'H', 'D', 'R');
	static final byte[] WEBP = "RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".getBytes(StandardCharsets.ISO_8859_1);
	static final byte[] ICO = bytes(0, 0, 1, 0, 1, 0, 16, 16);
	static final String SVG = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 10 10\"><circle r=\"4\" opacity=\"1\"/></svg>";

	@Test
	void idioma_es_en_o_pt() {
		accepted(LANGUAGE, "es");
		accepted(LANGUAGE, "pt");
		rejected(LANGUAGE, "fr");
		rejected(LANGUAGE, "ES");
		rejected(LANGUAGE, null);
	}

	@Test
	void zona_horaria_iana() {
		accepted(TIME_ZONE, "America/Argentina/Cordoba");
		accepted(TIME_ZONE, "UTC");
		rejected(TIME_ZONE, "America/Cordoba/Centro");
		rejected(TIME_ZONE, "");
		rejected(TIME_ZONE, -3);
	}

	@Nested
	class FormatoDeFecha {

		@Test
		void con_dia_mes_y_anio() {
			accepted(DATE_TIME_FORMAT, "dd/MM/yyyy HH:mm");
			accepted(DATE_TIME_FORMAT, "yyyy-MM-dd");
			rejected(DATE_TIME_FORMAT, "HH:mm");
			rejected(DATE_TIME_FORMAT, "dd/MM");
			rejected(DATE_TIME_FORMAT, "MM/yyyy");
		}

		@Test
		void hasta_40_caracteres() {
			String forty = "dd/MM/yyyy" + " ".repeat(30);
			accepted(DATE_TIME_FORMAT, forty);
			rejected(DATE_TIME_FORMAT, forty + " ");
		}

		@Test
		void solo_letras_de_fecha_y_un_patron_que_java_entiende() {
			rejected(DATE_TIME_FORMAT, "dd/MM/yyyy 'hs'");
			rejected(DATE_TIME_FORMAT, "dd/MM/yyyy G");
			rejected(DATE_TIME_FORMAT, "ddd/MM/yyyy");
		}
	}

	@Test
	void formato_de_numeros_soportado() {
		accepted(NUMBER_LOCALE, "es-AR");
		accepted(NUMBER_LOCALE, "en-US");
		rejected(NUMBER_LOCALE, "es_AR");
		rejected(NUMBER_LOCALE, "es");
		rejected(NUMBER_LOCALE, "xx-XX");
		rejected(NUMBER_LOCALE, "ES-ar");
	}

	@Test
	void limites_de_reportes_de_1_a_366_en_orden() {
		accepted(REPORT_LIMITS, limits(7, 30, 180));
		accepted(REPORT_LIMITS, limits(1, 1, 366));
		accepted(REPORT_LIMITS, limits(30, 30, 30.0));
		rejected(REPORT_LIMITS, limits(0, 30, 180));
		rejected(REPORT_LIMITS, limits(7, 30, 367));
		rejected(REPORT_LIMITS, limits(31, 30, 180));
		rejected(REPORT_LIMITS, limits(7, 181, 180));
		rejected(REPORT_LIMITS, limits(7.5, 30, 180));
		rejected(REPORT_LIMITS, limits(7, "30", 180));
		rejected(REPORT_LIMITS, Map.of("min_days", 7, "default_days", 30));
		rejected(REPORT_LIMITS, Map.of("min_days", 7, "default_days", 30, "max_days", 180, "otro", 1));
		rejected(REPORT_LIMITS, 30);
	}

	@Test
	void grafico_por_defecto() {
		accepted(DEFAULT_CHART, "donut");
		accepted(DEFAULT_CHART, "bar-horizontal");
		rejected(DEFAULT_CHART, "pie");
	}

	@Nested
	class LogoYFavicon {

		@Test
		void null_borra_la_imagen() {
			accepted(LOGO, null);
			accepted(FAVICON, null);
		}

		@Test
		void svg_png_y_webp_que_son_lo_que_dicen() {
			accepted(LOGO, dataUrl("png", PNG));
			accepted(LOGO, dataUrl("webp", WEBP));
			accepted(LOGO, dataUrl("svg+xml", SVG.getBytes(StandardCharsets.UTF_8)));
			accepted(LOGO, dataUrl("svg+xml", ("<?xml version=\"1.0\"?><!DOCTYPE svg PUBLIC \"-//W3C//DTD SVG 1.1//EN\" "
					+ "\"http://www.w3.org/Graphics/SVG/1.1/DTD/svg11.dtd\">" + SVG).getBytes(StandardCharsets.UTF_8)));
		}

		@Test
		void una_imagen_que_no_es_lo_que_dice_no_pasa() {
			rejected(LOGO, dataUrl("png", "no soy un png".getBytes(StandardCharsets.UTF_8)));
			rejected(LOGO, dataUrl("png", SVG.getBytes(StandardCharsets.UTF_8)));
			rejected(LOGO, dataUrl("webp", PNG));
			rejected(LOGO, dataUrl("webp", "RIFF".getBytes(StandardCharsets.US_ASCII)));
			rejected(LOGO, dataUrl("svg+xml", PNG));
			rejected(LOGO, dataUrl("svg+xml", "<html><body>hola</body></html>".getBytes(StandardCharsets.UTF_8)));
		}

		@Test
		void solo_esos_tipos_y_en_un_data_url_en_base64() {
			rejected(LOGO, dataUrl("gif", "GIF89a".getBytes(StandardCharsets.US_ASCII)));
			rejected(LOGO, dataUrl("x-icon", ICO));
			rejected(LOGO, "https://ejemplo.test/logo.png");
			rejected(LOGO, "data:image/png," + "abc");
			rejected(LOGO, "data:image/png;base64,");
			rejected(LOGO, "data:image/png;base64,A");
			rejected(LOGO, "data:image/png;base64,iVBO RW0K");
			rejected(LOGO, 5);
		}

		@Test
		void el_favicon_acepta_tambien_ico() {
			accepted(FAVICON, dataUrl("x-icon", ICO));
			accepted(FAVICON, dataUrl("vnd.microsoft.icon", ICO));
			accepted(FAVICON, dataUrl("png", PNG));
			rejected(FAVICON, dataUrl("x-icon", PNG));
		}

		@Test
		void hasta_512_kb() {
			byte[] max = Arrays.copyOf(PNG, 512 * 1024);
			accepted(LOGO, dataUrl("png", max));
			rejected(LOGO, dataUrl("png", Arrays.copyOf(PNG, 512 * 1024 + 1)));
		}

		@ParameterizedTest
		@ValueSource(strings = {
				"<svg><script>alert(1)</script></svg>",
				"<svg><SCRIPT>alert(1)</SCRIPT></svg>",
				"<svg>< script>alert(1)</script></svg>",
				"<svg onload=\"alert(1)\"></svg>",
				"<svg/onload=alert(1)>",
				"<svg><rect ONCLICK = \"alert(1)\"/></svg>",
				"<svg><rect x=\"1\"onmouseover=\"alert(1)\"/></svg>",
				"<svg><a href=\"javascript:alert(1)\"><text>x</text></a></svg>",
				"<svg><a href=\"JaVaScRiPt:alert(1)\"/></svg>",
				"<svg><a href=\"java\tscript:alert(1)\"/></svg>",
				"<svg><a href=\"&#106;avascript:alert(1)\"/></svg>",
				"<svg><a href=\"&#x6A;avascript:alert(1)\"/></svg>",
				"<svg><a href=\"&#X6a&#X61vascript:alert(1)\"/></svg>",
				"<svg><a href=\"java&#9;script:alert(1)\"/></svg>",
				"<svg><foreignObject><body/></foreignObject></svg>",
				"<svg><FOREIGNOBJECT/></svg>",
				"<!DOCTYPE svg [<!ENTITY js \"javascript:alert(1)\">]><svg><a href=\"&js;\"/></svg>",
				"<svg><set attributeName=\"href\" to=\"javascript:alert(1)\"/></svg>"})
		void un_svg_con_contenido_activo_no_pasa(String svg) {
			rejected(LOGO, dataUrl("svg+xml", svg.getBytes(StandardCharsets.UTF_8)));
			rejected(FAVICON, dataUrl("svg+xml", svg.getBytes(StandardCharsets.UTF_8)));
		}
	}

	@Test
	void un_ajuste_que_no_es_null_no_acepta_null() {
		for (String key : List.of(LANGUAGE, TIME_ZONE, DATE_TIME_FORMAT, NUMBER_LOCALE, REPORT_LIMITS, DEFAULT_CHART)) {
			assertThat(SettingRules.check(key, null)).extracting(RuleError::message).containsExactly("Falta el valor.");
		}
	}

	@Test
	void una_clave_que_no_es_de_un_ajuste_es_un_error_de_programacion() {
		assertThatThrownBy(() -> SettingRules.check("SYS-06", "aulaquest.test")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> SettingRules.check("PAR-01", 1)).isInstanceOf(IllegalArgumentException.class);
	}

	private static void accepted(String key, Object value) {
		assertThat(SettingRules.check(key, value)).as("%s con %s", key, value).isEmpty();
	}

	private static void rejected(String key, Object value) {
		assertThat(SettingRules.check(key, value)).as("%s con %s", key, value).isNotEmpty();
	}

	static String dataUrl(String subtype, byte[] content) {
		return "data:image/" + subtype + ";base64," + Base64.getEncoder().encodeToString(content);
	}

	private static Map<String, Object> limits(Object min, Object defaultDays, Object max) {
		Map<String, Object> limits = new LinkedHashMap<>();
		limits.put("min_days", min);
		limits.put("default_days", defaultDays);
		limits.put("max_days", max);
		return limits;
	}

	private static byte[] bytes(int... values) {
		byte[] bytes = new byte[values.length];
		for (int i = 0; i < values.length; i++) {
			bytes[i] = (byte) values[i];
		}
		return bytes;
	}
}
