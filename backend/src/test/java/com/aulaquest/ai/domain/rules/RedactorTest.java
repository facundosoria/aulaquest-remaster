package com.aulaquest.ai.domain.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.text.Normalizer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Todos los datos son inventados. */
class RedactorTest {

	private static final PersonData PERSON =
			new PersonData("Zoé María", "Álvarez de la Peña", "zoe.alvarez@escuela.test", "L-48213");

	private static final Redactor REDACTOR = new Redactor(PERSON);

	@ParameterizedTest
	@CsvSource(delimiter = '|', quoteCharacter = '"', value = {
			// Mayúsculas y tildes.
			"soy ÁLVAREZ | soy [apellido]",
			"soy alvarez | soy [apellido]",
			"me llamo ZOE | me llamo [nombre]",
			"zoé, maría. | [nombre].",
			"Zoé María Álvarez de la Peña | [nombre]",
			"PEÑA y pena | [apellido] y [apellido]",
			// Pegados a signos y a otras cosas.
			"(Zoe) | ([nombre])",
			"'alvarez'! | '[apellido]'!",
			"_zoe_ | _[nombre]_",
			"zoe2024 | [nombre]2024",
			"**Al**varez | **[apellido]",
			"miAlvarezClass | mi[apellido]Class",
			"ZoeAlvarez | [nombre]",
			"zoealvarez | [nombre]",
			"alvarezzoe | [apellido]",
			// Partidos y deletreados.
			"Alva-rez | [apellido]",
			"Á l v a r e z | [apellido]",
			"A.L.V.A.R.E.Z. | [apellido].",
			"Z o e | [nombre]",
			// Correo propio, ajeno, pegado y partido.
			"zoe.alvarez@escuela.test | [correo]",
			"ZOE . ALVAREZ @ ESCUELA . TEST | [correo]",
			"mail:otro.alumno@correo.test. | mail:[correo].",
			"<beto_9+x@sub.dominio.test> | <[correo]>",
			"beto @ correo.test | [correo]",
			"beto@gmail | [correo]",
			// Legajo, con y sin el prefijo.
			"legajo L-48213 | legajo [legajo]",
			"leg48213 | leg[legajo]",
			"48.213 | [legajo]",
			"4 8 2 1 3 | [legajo]",
			// Identificadores.
			"id 3f2b8c1e-9a4d-4e7b-8f10-2b3c4d5e6f70 | id [identificador]",
			"X3F2B8C1E-9A4D-4E7B-8F10-2B3C4D5E6F70X | X[identificador]X",
			"3f2b8c1e9a4d4e7b8f102b3c4d5e6f70 | [identificador]",
			// Números de 8 a 12 dígitos, seguidos o agrupados.
			"dni 12345678 | dni [número]",
			"dni12345678x | dni[número]x",
			"123456789012 | [número]",
			"12.345.678 | [número]",
			"12 345 678 | [número]",
			"20-12345678-9 | [número]",
			"351 123-4567 | [número]",
	})
	void reemplaza_cada_dato_por_su_marca(String written, String expected) {
		assertThat(REDACTOR.redact(written)).isEqualTo(expected);
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"el número 1234567 queda",
			"1234567890123 tiene trece",
			"1.234.567",
			"el 2026-12-21 a las 10 20 30",
			"@Override public void penalizar()",
			"A @ B es el producto de matrices",
			"la la land, de Delaware",
			"una zoología y el marinero",
			"int[] v = {10, 20, 30, 40, 50};",
	})
	void lo_que_no_es_un_dato_queda_como_estaba(String written) {
		assertThat(REDACTOR.redact(written)).isEqualTo(written);
	}

	@ParameterizedTest
	@ValueSource(strings = {
			// Ancho cero y guion blando en el medio.
			"Al\u200Bva\u00ADrez",
			"Al\u200D\u2060varez",
			"Al\u0000varez",
			// Controles de dirección y marcas que sobran.
			"\u202EAlvarez",
			"A\u0336l\u0336v\u0336a\u0336r\u0336e\u0336z\u0336",
			// Ancho completo, letras matemáticas y rodeadas.
			"Ａｌｖａｒｅｚ",
			"\uD835\uDC00\uD835\uDC25\uD835\uDC2F\uD835\uDC1A\uD835\uDC2B\uD835\uDC1E\uD835\uDC33",
			// Separadores que no son el espacio común.
			"Alva\u00A0rez",
			"Alva\u2011rez",
			"Alva\n-rez",
	})
	void ningun_truco_de_unicode_deja_pasar_el_apellido(String written) {
		assertThat(REDACTOR.redact("x " + written + " y")).containsOnlyOnce("[apellido]")
				.doesNotContainIgnoringCase("varez").startsWith("x ").endsWith(" y");
	}

	@Test
	void compuesto_y_descompuesto_dan_lo_mismo_en_el_texto_y_en_el_dato() {
		String composed = "Hola, soy Zoé Álvarez de la Peña.";
		String decomposed = Normalizer.normalize(composed, Normalizer.Form.NFD);
		Redactor fromDecomposed = new Redactor(new PersonData(Normalizer.normalize("Zoé María", Normalizer.Form.NFD),
				Normalizer.normalize("Álvarez de la Peña", Normalizer.Form.NFD), null, null));

		for (Redactor redactor : new Redactor[] { REDACTOR, fromDecomposed }) {
			for (String text : new String[] { composed, decomposed }) {
				assertThat(redactor.redact(text)).isEqualTo("Hola, soy [nombre].");
			}
		}
	}

	@Test
	void numeros_con_digitos_de_otros_alfabetos_o_partidos_por_invisibles() {
		assertThat(REDACTOR.redact("１２３４５６７８")).isEqualTo("[número]");
		assertThat(REDACTOR.redact("١٢٣٤٥٦٧٨")).isEqualTo("[número]");
		assertThat(REDACTOR.redact("1234\u200B5678")).isEqualTo("[número]");
		assertThat(REDACTOR.redact("otro＠correo.test")).isEqualTo("[correo]");
	}

	@Test
	void un_dni_seguido_de_mas_grupos_no_se_escapa() {
		assertThat(REDACTOR.redact("12.345.678 1234567")).doesNotContain("345").doesNotContain("678");
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', quoteCharacter = '"', value = {
			"soy Li, ok | soy [nombre], ok",
			"liwu | [nombre]",
			"LiWu | [nombre]",
			"la libreria limpia | la libreria limpia",
	})
	void un_nombre_corto_no_rompe_otras_palabras(String written, String expected) {
		assertThat(new Redactor(new PersonData("Li", "Wu", null, null)).redact(written)).isEqualTo(expected);
	}

	@Test
	void escrituras_sin_espacios_y_apellido_con_apostrofo() {
		Redactor chino = new Redactor(new PersonData("伟", "王", null, null));
		assertThat(chino.redact("我是王伟。")).isEqualTo("我是[nombre]。");

		Redactor hangul = new Redactor(new PersonData("민준", "김", null, null));
		assertThat(hangul.redact("저는김민준입니다")).isEqualTo("저는[nombre]입니다");
		assertThat(hangul.redact(Normalizer.normalize("김 민준", Normalizer.Form.NFD))).isEqualTo("[nombre]");

		Redactor apostrofo = new Redactor(new PersonData(null, "O'Brien", null, null));
		assertThat(apostrofo.redact("OBrien, O Brien y O’Brien")).isEqualTo("[apellido], [apellido] y [apellido]");
	}

	@Test
	void sin_datos_de_la_persona_igual_saca_correos_y_numeros() {
		Redactor anonymous = new Redactor(new PersonData(null, "  ", null, "7"));

		assertThat(anonymous.redact("a@b.test y 7, 87654321")).isEqualTo("[correo] y 7, [número]");
		assertThat(PERSON.toString()).isEqualTo("PersonData[oculto]");
	}
}
