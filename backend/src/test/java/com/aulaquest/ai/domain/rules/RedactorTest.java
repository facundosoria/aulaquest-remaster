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
			// De 8 a 12 dígitos seguidos.
			"dni 12345678 | dni [número]",
			"dni12345678x | dni[número]x",
			"123456789012 | [número]",
			// Documento con puntos de miles y CUIL.
			"dni 12.345.678. | dni [número].",
			"(12.345.678-9) | ([número]-9)",
			"20-12345678-9 | [número]",
			// En otra forma sale solo el tramo de 8 dígitos seguidos.
			"20 12345678 9 | 20 [número] 9",
			// Teléfonos: con + o con 0 y código de área, de 10 a 13 dígitos.
			"+54 9 351 555-1234 | [número]",
			"tel:+54-11-4555-1234, | tel:[número],",
			"+5493515551234 | [número]",
			"+1 555 123 4567 | [número]",
			"0351 555-1234 | [número]",
			"011 4555 1234 | [número]",
			"0351-15-555-1234 | [número]",
			"02966 42-1234 | [número]",
			"0351 555-1234 100 | [número] 100",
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
			// Números que están juntos pero no son uno.
			"dio 1234567 100",
			"la salida es\n100\n200\n300",
			"for x in range(1000 - 2000)",
			"128 256 512",
			"[1000 2000]\n[3000 4000]",
			"error en 404 500 503",
			"de 2020-2024",
			"192.168.100.200 y 10.100.200.300",
			"versión 4.17.21 y 10.000.000.000",
			// Formas que la lista no tiene.
			"12 345 678",
			"351 123-4567",
			"(0351) 555-1234",
			"+54.351.555.1234",
			"x = +3.14159",
			"+54 351 5555",
			"+54 351  555-1234",
			"+1000 2000 3000",
			"+54 9 351\n555-1234",
			"+54\u2028351 555 1234",
			"0351  555-1234",
			"0100 1000 0110",
			"010 100 200 300",
			// Nombres dentro de otra palabra.
			"Alvarezes y Marinazoe",
			// Código que se parece a un correo.
			"return x\n\n@app.route('/b')",
			"    int x\n    @org.junit.jupiter.api.Test",
			"}\r\n@jakarta.persistence.Id",
			"x\u2028@app.route",
			"public @org.jspecify.annotations.Nullable String nombre;",
			"x = y @app.route('/b')",
			"/** {@code null} y {@link java.util.List} */",
			"class A {@Override",
			"`@pytest.fixture`",
			"npm i react@18 lodash@4.17.21 @angular/core@17.0.0",
			"pkg@4.0.0-rc.1",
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
	void un_dni_seguido_de_otro_numero_sale_solo() {
		assertThat(REDACTOR.redact("12.345.678 1234567")).isEqualTo("[número] 1234567");
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', quoteCharacter = '"', value = {
			"mail='otro@correo.test' | mail='[correo]'",
			"MAIL=otro@correo.test | MAIL=[correo]",
			"?x=1&email=\"beto@correo.test\" | ?x=1&email=\"[correo]\"",
			"'beto@correo.test' | '[correo]'",
			"{beto@correo.test} | {[correo]}",
			"mail{beto@correo.test} | mail{[correo]}",
			"o'brien@correo.test | [correo]",
			"beto @correo.test | [correo]",
			"beto@Correo.Test | [correo]",
			"beto@163.com | [correo]",
			// Lo que sigue al correo no lo deja salir.
			"beto@correo.test.2 | [correo].2",
			"beto@correo.com.2024 | [correo].2024",
			"(ver beto@correo.com.1) | (ver [correo].1)",
			"beto@correo.com.2024-01.7 | [correo].2024-01.7",
	})
	void un_correo_sale_sin_llevarse_lo_que_lo_rodea(String written, String expected) {
		assertThat(REDACTOR.redact(written)).isEqualTo(expected);
	}

	@Test
	void un_correo_cortado_despues_del_arroba_tambien_sale() {
		assertThat(REDACTOR.redact("beto@\ncorreo.test")).isEqualTo("[correo]");
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', quoteCharacter = '"', value = {
			// Nombre y apellido juntos salen como una sola marca.
			"claraPerez | [nombre]",
			"clara_perez | [nombre]",
			"CLARA-PEREZ | [nombre]",
			"PEREZClara | [nombre]",
			"miClara | mi[nombre]",
			"PEREZTutor | [apellido]Tutor",
			"id_perez_2 | id_[apellido]_2",
			"clara2 | [nombre]2",
			"Clara declaró | [nombre] declaró",
			"declarar, aclarado, Claras, superperez | declarar, aclarado, Claras, superperez",
			"de-cla-rar | de-cla-rar",
	})
	void un_nombre_sale_como_palabra_o_parte_de_un_identificador(String written, String expected) {
		assertThat(new Redactor(new PersonData("Clara", "Perez", null, null)).redact(written)).isEqualTo(expected);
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
