package com.aulaquest.courses.domain.rules;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.aulaquest.courses.domain.rules.RosterCsv.Problem;
import com.aulaquest.courses.domain.rules.RosterCsv.Result;
import com.aulaquest.courses.domain.rules.RosterCsv.Row;
import com.aulaquest.courses.domain.rules.RosterCsv.RowError;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RosterCsvTest {

	private static final String HEADER = "email,first_names,last_names,student_number\n";

	@Test
	void coma_punto_y_coma_marca_inicial_y_windows_1252_dan_las_mismas_filas() {
		String comas = HEADER + "Ana@Example.com,  María   José ,Núñez,10\nb@example.com,Beto,\"Paz, Sosa\",\n";
		String puntos = "email;first_names;last_names;student_number\r\nana@example.com;María José;Núñez;10\r\n"
				+ "b@example.com;Beto;Paz, Sosa;\r\n";
		List<Row> esperado = List.of(new Row(2, "ana@example.com", "María José", "Núñez", "10"),
				new Row(3, "b@example.com", "Beto", "Paz, Sosa", null));

		assertThat(read(comas).accepted()).isEqualTo(esperado);
		assertThat(read(puntos).accepted()).isEqualTo(esperado);
		assertThat(read("\uFEFF" + comas).accepted()).isEqualTo(esperado);
		assertThat(read(comas.getBytes(Charset.forName("windows-1252"))).accepted()).isEqualTo(esperado);
	}

	@Test
	void las_columnas_van_en_cualquier_orden_y_el_legajo_puede_faltar() {
		assertThat(read("\"last_names\";email;first_names\rPaz;a@example.com;Ana").accepted())
				.containsExactly(new Row(2, "a@example.com", "Ana", "Paz", null));
	}

	@Test
	void entran_las_buenas_y_las_demas_vuelven_con_fila_y_codigo_sin_el_contenido() {
		StringBuilder file = new StringBuilder("email,first_names,last_names\n");
		for (int i = 1; i <= 6; i++) {
			file.append("p").append(i).append("@example.com,Ana,Paz\n");
		}
		file.append("mal escrito,Ana,Paz\n")
				.append("P1@EXAMPLE.COM,Ana,Paz\n")
				.append("x@example.org,Ana,Paz\n")
				.append("y@example.com,=1+1,Paz\n");

		// Lo que en la aplicación contesta identity.
		Result result = RosterCsv.read(bytes(file.toString()), row -> row.email().endsWith("@example.com")
				? List.of()
				: List.of(new Problem(RosterCsv.EMAIL, "DE_LA_CUENTA")));

		assertThat(result.rows()).isEqualTo(10);
		assertThat(result.accepted()).hasSize(6);
		assertThat(result.duplicated()).isEqualTo(1);
		assertThat(result.rejected()).isEqualTo(3);
		assertThat(result.errors()).containsExactly(new RowError(8, "email", "DE_LA_CUENTA"),
				new RowError(9, "email", "DUPLICATE"), new RowError(10, "email", "DE_LA_CUENTA"),
				new RowError(11, "first_names", "FORMULA"));
	}

	@Test
	void una_fila_rechazada_no_le_saca_el_lugar_a_una_posterior_con_el_mismo_correo_o_legajo() {
		Result result = RosterCsv.read(
				bytes(HEADER + "a@example.com,Ana (h),Paz,1\na@example.com,Ana,Paz,1\nb@example.com,Beto,Sosa,1\n"),
				row -> row.firstNames().contains("(") ? List.of(new Problem("first_names", "DE_LA_CUENTA")) : List.of());

		assertThat(result.accepted()).extracting(Row::number).containsExactly(3);
		assertThat(result.errors()).containsExactly(new RowError(2, "first_names", "DE_LA_CUENTA"),
				new RowError(4, "student_number", "DUPLICATE"));
	}

	@ParameterizedTest
	@ValueSource(strings = {"=A1", "+54", "-x", "@suma", "  =A1", "\tAna", "\"\rAna\""})
	void una_celda_que_empieza_como_formula_es_un_error_de_su_fila(String cell) {
		assertThat(errorsOf("a@example.com,Ana,Paz," + cell)).containsExactly(new RowError(2, "student_number", "FORMULA"));
	}

	@ParameterizedTest
	@ValueSource(strings = {"An\0a", "An\ta", "Ana\u0085", "An\u2028a", "\"Ana\nMaría\"", "\"Ana\r\nMaría\""})
	void un_nulo_un_control_o_un_salto_de_linea_en_una_celda_es_un_error_de_su_fila(String cell) {
		Result result = read(HEADER + "a@example.com," + cell + ",Paz,1\nb@example.com,Beto,Sosa,2\n");

		// El renglón de adentro de las comillas no cuenta como fila: la que sigue es la 3.
		assertThat(result.errors()).containsExactly(new RowError(2, "first_names", "INVALID_CHARACTER"));
		assertThat(result.accepted()).extracting(Row::number).containsExactly(3);
	}

	@Test
	void un_byte_que_windows_1252_no_define_es_un_error_de_su_fila() {
		byte[] file = bytes(HEADER + "a@example.com,An?,Paz,1\n");
		file[HEADER.length() + "a@example.com,An".length()] = (byte) 0x81;

		assertThat(read(file).errors()).containsExactly(new RowError(2, "first_names", "INVALID_CHARACTER"));
	}

	@Test
	void las_comillas_dobladas_y_el_separador_entre_comillas_son_parte_del_texto() {
		assertThat(read(HEADER + "a@example.com,\"Ana \"\"Ani\"\"\",\"Paz,\",\"1\"\"\"").accepted())
				.containsExactly(new Row(2, "a@example.com", "Ana \"Ani\"", "Paz,", "1\""));
	}

	@Test
	void el_legajo_de_30_entra_y_el_de_31_no_y_se_mide_sin_los_espacios_de_alrededor() {
		assertThat(read(HEADER + "a@example.com,Ana,Paz,  " + "1".repeat(30) + "  ").accepted()).hasSize(1);
		assertThat(errorsOf("a@example.com,Ana,Paz," + "1".repeat(31)))
				.containsExactly(new RowError(2, "student_number", "TOO_LONG"));
	}

	@Test
	void la_cuenta_se_comprueba_con_el_nombre_compuesto_y_con_un_solo_espacio() {
		String hangul = "가".repeat(100);
		String decomposed = Normalizer.normalize(hangul, Normalizer.Form.NFD);
		assertThat(decomposed).hasSizeGreaterThan(100);
		List<Row> checked = new ArrayList<>();

		RosterCsv.read(bytes("email,first_names,last_names\n a@example.com ," + decomposed + ",De    la  Paz"), row -> {
			checked.add(row);
			return List.of();
		});

		assertThat(checked).containsExactly(new Row(2, "a@example.com", hangul, "De la Paz", null));
	}

	@ParameterizedTest
	@ValueSource(strings = {",Ana,Paz", "a@example.com,  ,Paz", "a@example.com,Ana,\"\""})
	void sin_correo_nombres_o_apellidos_la_fila_no_entra(String line) {
		assertThat(read("email,first_names,last_names\n" + line).errors()).extracting(RowError::code)
				.containsExactly("REQUIRED");
	}

	@Test
	void una_fila_con_celdas_de_mas_o_de_menos_es_un_error_y_las_vacias_se_saltean() {
		Result result = read(HEADER + ",,,\n\na@example.com,Ana,Paz\nb@example.com,Beto,Sosa,2,x,y,z\n");

		assertThat(result.rows()).isEqualTo(2);
		assertThat(result.errors()).containsExactly(new RowError(4, "row", "COLUMN_COUNT"),
				new RowError(5, "row", "COLUMN_COUNT"));
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"",
			"\n" + HEADER + "a@example.com,Ana,Paz,1",
			HEADER,
			HEADER + ",,,\n",
			"email,first_names\na@example.com,Ana",
			"email,first_names,last_names,extra\na@example.com,Ana,Paz,x",
			"email,first_names,last_names,email\na@example.com,Ana,Paz,x",
			"email,first_names,last_names,\na@example.com,Ana,Paz,",
			"email,first_names,last_names,student_number,student_number,student_number\na@example.com,Ana,Paz,1,2,3",
			"email,first_names;last_names\na@example.com,Ana,Paz",
			HEADER + "a@example.com,\"Ana,Paz,1\nb@example.com,Beto,Sosa,2\n",
			HEADER + "a@example.com,\"Ana\"x,Paz,1",
			HEADER + "a@example.com,An\"a,Paz,1",
	})
	void lo_que_no_se_puede_leer_rechaza_el_archivo_entero(String file) {
		assertRejected(bytes(file), ProblemType.VALIDATION_ERROR);
	}

	@ParameterizedTest
	@CsvSource({"UTF-16", "UTF-16LE", "UTF-16BE"})
	void utf_16_se_rechaza_con_o_sin_marca(String charset) {
		assertRejected((HEADER + "a@example.com,Ana,Paz,1").getBytes(Charset.forName(charset)),
				ProblemType.VALIDATION_ERROR);
	}

	@Test
	void entran_1000_filas_y_con_1001_no_entra_nada() {
		StringBuilder file = new StringBuilder(HEADER);
		for (int i = 0; i < 1000; i++) {
			file.append("p").append(i).append("@example.com,Ana,Paz,\n");
		}
		assertThat(read(file.toString()).accepted()).hasSize(1000);

		assertRejected(bytes(file + "q@example.com,Ana,Paz,\n"), ProblemType.VALIDATION_ERROR);
	}

	@Test
	void pasar_de_256_KB_es_413_antes_de_mirar_el_contenido() {
		byte[] relleno = bytes(HEADER + "a@example.com,Ana,Paz,1\n" + "\n".repeat(RosterCsv.MAX_BYTES));
		byte[] limite = Arrays.copyOf(relleno, RosterCsv.MAX_BYTES);
		assertThat(read(limite).accepted()).hasSize(1);

		// Ni un archivo en UTF-16 ni uno sin encabezado llegan a mirarse si pasan el tope.
		byte[] grande = new byte[RosterCsv.MAX_BYTES + 1];
		grande[0] = (byte) 0xFF;
		grande[1] = (byte) 0xFE;
		assertRejected(grande, ProblemType.PAYLOAD_TOO_LARGE);
	}

	@Test
	void una_fila_escrita_como_texto_no_lleva_datos_de_la_persona() {
		Result result = read(HEADER + "reservado@example.com,Nombrereservado,Apellidoreservado,L-reservado\n");

		assertThat(result.accepted().toString()).isEqualTo("[Row[number=2]]");
		assertThat(result.toString()).doesNotContain("reservado");
	}

	private static void assertRejected(byte[] file, ProblemType type) {
		assertThatThrownBy(() -> read(file)).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(type));
	}

	private static List<RowError> errorsOf(String line) {
		return read(HEADER + line).errors();
	}

	private static byte[] bytes(String text) {
		return text.getBytes(StandardCharsets.UTF_8);
	}

	private static Result read(String text) {
		return read(bytes(text));
	}

	private static Result read(byte[] file) {
		return RosterCsv.read(file, row -> List.of());
	}
}
