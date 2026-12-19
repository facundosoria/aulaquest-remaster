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
			accepted(LOGO, svg("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" + SVG));
		}

		/** Lo que traen los SVG de los editores, y lo que se parece a algo prohibido sin serlo. */
		@ParameterizedTest
		@ValueSource(strings = {
				"<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\">"
						+ "<defs><linearGradient id=\"g\"/></defs><use xlink:href=\"#g\"/><a href=\"https://aulaquest.test\">x</a></svg>",
				"<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:inkscape=\"http://www.inkscape.org/namespaces/inkscape\" "
						+ "inkscape:version=\"1.3\"><!-- hecho a mano --><title>Logo &amp; marca</title>"
						+ "<text font-family=\"sans\">&#8364; &lt;script&gt;</text></svg>",
				"<s:svg xmlns:s=\"http://www.w3.org/2000/svg\"><s:circle r=\"4\"/></s:svg>",
				"<svg xmlns=\"http://www.w3.org/2000/svg\"><animate attributeName=\"opacity\" to=\"0\"/>"
						+ "<set attributeName=\"fill\" to=\"red\"/><rect width=\"2\" data-online=\"1\"/></svg>",
				"<svg xmlns=\"http://www.w3.org/2000/svg\"><a href=\"datos.svg\">x</a><a href=\"/java/script:1\">y</a></svg>"})
		void un_svg_comun_pasa(String svg) {
			accepted(LOGO, svg(svg));
			accepted(FAVICON, svg(svg));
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

		/**
		 * Las mismas formas y otras, dentro de un {@code <svg>} bien formado y en su namespace: así cada
		 * una cae por lo que trae y no por no ser un SVG. Incluye las que encontró la revisión.
		 */
		@ParameterizedTest
		@ValueSource(strings = {
				// script y foreignObject, con prefijo, en otro namespace o en mayúsculas
				"<script>alert(1)</script>",
				"<SCRIPT>alert(1)</SCRIPT>",
				"<s:script xmlns:s=\"http://www.w3.org/2000/svg\">alert(1)</s:script>",
				"<h:script xmlns:h=\"http://www.w3.org/1999/xhtml\">alert(document.domain)</h:script>",
				"<x:script xmlns:x=\"urn:otro\">alert(1)</x:script>",
				"<g><g><script>alert(1)</script></g></g>",
				"<foreignObject><div xmlns=\"http://www.w3.org/1999/xhtml\">x</div></foreignObject>",
				"<s:foreignObject xmlns:s=\"http://www.w3.org/2000/svg\"/>",
				"<FOREIGNOBJECT/>",
				// HTML adentro, aunque no sea script
				"<h:img xmlns:h=\"http://www.w3.org/1999/xhtml\" src=\"x\"/>",
				"<iframe src=\"https://ejemplo.test\"/>",
				"<embed src=\"https://ejemplo.test\"/>",
				"<object data=\"https://ejemplo.test\"/>",
				// atributos on…, con o sin prefijo
				"<rect onclick=\"alert(1)\"/>",
				"<rect ONMOUSEOVER=\"alert(1)\"/>",
				"<rect x:onclick=\"alert(1)\" xmlns:x=\"urn:otro\"/>",
				"<rect s:onclick=\"alert(1)\" xmlns:s=\"http://www.w3.org/2000/svg\"/>",
				// href con javascript: o data:, con prefijo, entidades, mayúsculas, espacios y controles
				"<a href=\"javascript:alert(1)\">x</a>",
				"<a xlink:href=\"javascript:alert(1)\" xmlns:xlink=\"http://www.w3.org/1999/xlink\">x</a>",
				"<a l:href=\"javascript:alert(1)\" xmlns:l=\"http://www.w3.org/1999/xlink\">x</a>",
				"<a HREF=\"javascript:alert(1)\">x</a>",
				"<a href=\"  JaVaScRiPt:alert(1)\">x</a>",
				"<a href=\"&#106;avascript&#58;alert(1)\">x</a>",
				"<a href=\"&#x6A;ava&#x0A;script:alert(1)\">x</a>",
				"<a href=\"java&#9;script&#x3A;alert(1)\">x</a>",
				"<a href=\"java&#x1;script:alert(1)\">x</a>",
				"<a href=\"&#xFEFF;javascript:alert(1)\">x</a>",
				"<a href=\"vbscript:msgbox(1)\">x</a>",
				"<use href=\"data:image/svg+xml;base64,PHN2Zy8+\"/>",
				"<image href=\" DATA:text/html,x\"/>",
				// entidades con nombre: en XML no existen sin DOCTYPE, el documento está mal formado
				"<a href=\"javascript&colon;alert(1)\">x</a>",
				"<a href=\"java&Tab;script&#58;alert(1)\">x</a>",
				"<text>&nbsp;</text>",
				// animaciones que cambian un href o un on…
				"<a><set attributeName=\"href\" to=\"javascript:alert(1)\"/>x</a>",
				"<a><set attributeName=\" xlink:href \" to=\"javascript:alert(1)\"/>x</a>",
				"<a><animate attributeName=\"HREF\" values=\"javascript:alert(1)\"/>x</a>",
				"<a><s:set xmlns:s=\"http://www.w3.org/2000/svg\" attributeName=\"x:href\" to=\"javascript:alert(1)\"/>x</a>",
				"<rect><set attributeName=\"onclick\" to=\"alert(1)\"/></rect>",
				"<rect><animateTransform attributeName=\"onmouseover\" values=\"alert(1)\"/></rect>",
				// instrucciones de proceso
				"<?xml-stylesheet type=\"text/xsl\" href=\"#x\"?>"})
		void dentro_de_un_svg_bien_formado_el_contenido_activo_no_pasa(String inner) {
			String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\">" + inner + "</svg>";
			rejected(LOGO, svg(svg));
			rejected(FAVICON, svg(svg));
		}

		@ParameterizedTest
		@ValueSource(strings = {
				// la raíz tiene que ser svg en el namespace de SVG
				"<svg><circle r=\"4\"/></svg>",
				"<svg xmlns=\"http://www.w3.org/1999/xhtml\"/>",
				"<s:svg xmlns:s=\"urn:otro\"/>",
				"<g xmlns=\"http://www.w3.org/2000/svg\"/>",
				"<!-- <svg> --><html xmlns=\"http://www.w3.org/1999/xhtml\"><body><script>alert(1)</script></body></html>",
				"<html xmlns=\"http://www.w3.org/1999/xhtml\"><svg xmlns=\"http://www.w3.org/2000/svg\"/></html>",
				// sin DOCTYPE, ni siquiera el de SVG 1.1, ni entidades propias o externas
				"<!DOCTYPE svg PUBLIC \"-//W3C//DTD SVG 1.1//EN\" \"http://www.w3.org/Graphics/SVG/1.1/DTD/svg11.dtd\">"
						+ "<svg xmlns=\"http://www.w3.org/2000/svg\"/>",
				"<!DOCTYPE svg [<!ENTITY x \"y\">]><svg xmlns=\"http://www.w3.org/2000/svg\"><text>&x;</text></svg>",
				"<!DOCTYPE svg [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><svg xmlns=\"http://www.w3.org/2000/svg\">&x;</svg>",
				// mal formado
				"<svg xmlns=\"http://www.w3.org/2000/svg\">",
				"<svg xmlns=\"http://www.w3.org/2000/svg\" onload=alert(1)/>",
				"<svg xmlns=\"http://www.w3.org/2000/svg\"/><svg xmlns=\"http://www.w3.org/2000/svg\"/>",
				"<svg xmlns=\"http://www.w3.org/2000/svg\"><x:a xmlns:y=\"urn:otro\"/></svg>",
				""})
		void lo_que_no_es_un_svg_bien_formado_no_pasa(String svg) {
			rejected(LOGO, svg(svg));
			rejected(FAVICON, svg(svg));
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

	private static String svg(String svg) {
		return dataUrl("svg+xml", svg.getBytes(StandardCharsets.UTF_8));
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
