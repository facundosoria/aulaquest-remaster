package com.aulaquest.grader.archive;

import static com.aulaquest.grader.archive.Tar.ROOT;
import static com.aulaquest.grader.archive.Tar.tar;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TarReaderTest {

	private static final byte[] NOTHING = new byte[0];

	private static void rejects(byte[] archive, String reason) {
		assertThatThrownBy(() -> TarReader.read(new ByteArrayInputStream(archive), "SOURCE"))
				.isInstanceOfSatisfying(ArchiveRejected.class,
						e -> assertThat(e.reason()).isEqualTo("SOURCE_" + reason));
	}

	private static Map<String, byte[]> read(Tar tar) throws Exception {
		return TarReader.read(tar.stream(), "SOURCE");
	}

	@Test
	void lee_un_tar_como_el_de_github() throws Exception {
		String longName = "a".repeat(120) + ".java";

		Map<String, byte[]> files = read(tar().pax('g', "comment", "a".repeat(40))
				.entry('5', ROOT, NOTHING)
				.entry('5', ROOT + "src/", NOTHING)
				.file("src/Suma.java", "class Suma {}")
				.file(".gitignore", "")
				.pax('x', "path", ROOT + "src/" + longName)
				.entry('0', "cortado", "x".getBytes(UTF_8))
				.file("despues.java", ""));

		assertThat(files).containsOnlyKeys("src/Suma.java", ".gitignore", "src/" + longName, "despues.java");
		assertThat(files.get("src/Suma.java")).asString(UTF_8).isEqualTo("class Suma {}");
	}

	@ParameterizedTest
	@ValueSource(chars = { '1', '2', '3', '4', '6', '7', 'S', 'L', 'K', 'D' })
	void un_enlace_un_dispositivo_o_un_tipo_raro_no_entra(char type) {
		rejects(tar().entry(type, ROOT + "clave", NOTHING).end(), "ENTRY_TYPE");
	}

	@ParameterizedTest
	@ValueSource(strings = { "../x", "a/../../x", "a/..", "./x", "a/./x", "a//x", "a\\..\\x", "-Jx.java", "-d/A.java", "a/-x", "C:/x", "C:x", "x:flujo",
			"CON", "nul.txt", "a/Com1.java", "lpt9", "AUX/x", "punto.", "espacio ", "a b", "tab\tx", "salto\nx",
			"campana\007", "borrar\177", "ñandú.java", "a*b", "a?b", "a|b", "a<b", "a\"b" })
	void un_nombre_fuera_de_lo_permitido_no_entra(String name) {
		rejects(tar().file(name, "x").end(), "ENTRY_NAME");
	}

	@Test
	void una_ruta_absoluta_o_un_nul_en_el_nombre_largo_no_entran() {
		rejects(tar().entry('0', "/etc/passwd", NOTHING).end(), "ENTRY_NAME");
		rejects(tar().pax('x', "path", ROOT + "a\0b").entry('0', "x", NOTHING).end(), "ENTRY_NAME");
		rejects(tar().pax('x', "path", ROOT + "../x").entry('0', ROOT + "inocente", NOTHING).end(), "ENTRY_NAME");
	}

	@Test
	void dos_nombres_que_chocan_no_entran() {
		rejects(tar().file("A.java", "1").file("a.java", "2").end(), "NAME_COLLISION");
		rejects(tar().file("src/A.java", "1").file("Src/B.java", "2").end(), "NAME_COLLISION");
		rejects(tar().file("a.java", "1").file("a.java", "2").end(), "NAME_COLLISION");
		rejects(tar().file("a", "1").file("a/b", "2").end(), "NAME_COLLISION");
		rejects(tar().file("a/b", "1").file("a", "2").end(), "NAME_COLLISION");
	}

	@Test
	void todo_cuelga_de_una_sola_carpeta() {
		rejects(tar().file("a", "1").entry('0', "otra/b", NOTHING).end(), "LAYOUT");
		rejects(tar().entry('0', "suelto.java", NOTHING).end(), "LAYOUT");
	}

	@Test
	void hasta_5000_entradas() throws Exception {
		Tar tar = tar();
		for (int i = 0; i < TarReader.MAX_ENTRIES; i++) {
			tar.file("f" + i, "");
		}
		assertThat(read(tar)).hasSize(5000);

		rejects(tar.file("una-mas", "").end(), "TOO_MANY_ENTRIES");
	}

	@Test
	void las_carpetas_tambien_cuentan_como_entradas() {
		Tar tar = tar();
		for (int i = 0; i <= TarReader.MAX_ENTRIES; i++) {
			tar.entry('5', ROOT + "d" + i + "/", NOTHING);
		}

		rejects(tar.end(), "TOO_MANY_ENTRIES");
	}

	@Test
	void un_archivo_hasta_10_mib_aunque_el_encabezado_prometa_mas_sin_traerlo() throws Exception {
		byte[] justo = new byte[TarReader.MAX_FILE_BYTES];
		assertThat(read(tar().entry('0', ROOT + "a", justo)).get("a")).hasSize(justo.length);

		rejects(tar().entry('0', ROOT + "a", new byte[TarReader.MAX_FILE_BYTES + 1]).end(), "FILE_TOO_LARGE");
		rejects(tar().entry('0', ROOT + "a", NOTHING, 077777777777L).end(), "FILE_TOO_LARGE");
	}

	@Test
	void hasta_50_mib_entre_todos() throws Exception {
		byte[] ten = new byte[TarReader.MAX_FILE_BYTES];
		Tar tar = tar();
		for (int i = 0; i < 5; i++) {
			tar.entry('0', ROOT + "f" + i, ten);
		}
		assertThat(read(tar)).hasSize(5);

		rejects(tar.file("una-mas", "x").end(), "TOTAL_TOO_LARGE");
	}

	@Test
	void hasta_32_niveles_y_256_bytes_sin_contar_la_carpeta_de_github() throws Exception {
		String deep = "d/".repeat(31) + "f";
		String longest = "a".repeat(200) + "/" + "b".repeat(55);
		assertThat(read(tar().pax('x', "path", ROOT + deep).entry('0', "x", NOTHING)
				.pax('x', "path", ROOT + longest).entry('0', "x", NOTHING))).containsOnlyKeys(deep, longest);

		rejects(tar().pax('x', "path", ROOT + "d/" + deep).entry('0', "x", NOTHING).end(), "TOO_DEEP");
		rejects(tar().pax('x', "path", ROOT + longest + "b").entry('0', "x", NOTHING).end(), "PATH_TOO_LONG");
	}

	@Test
	void un_pax_que_cambia_el_tamano_el_enlace_o_lo_que_sigue_no_entra() {
		rejects(tar().pax('x', "size", "1").file("a", "x").end(), "ENTRY_TYPE");
		rejects(tar().pax('x', "linkpath", "/etc/passwd").file("a", "x").end(), "ENTRY_TYPE");
		rejects(tar().pax('x', "GNU.sparse.realsize", "1000000000").file("a", "x").end(), "ENTRY_TYPE");
		rejects(tar().pax('g', "path", ROOT + "a").file("b", "x").end(), "ENTRY_TYPE");
		rejects(tar().file("a", "x").pax('g', "comment", "tarde").end(), "UNREADABLE");
		rejects(tar().pax('x', "comment", "a".repeat(5000)).file("a", "x").end(), "UNREADABLE");
		rejects(tar().pax('x', "comment", "a").pax('x', "comment", "b").file("a", "x").end(), "UNREADABLE");
		rejects(tar().file("a", "x").pax('x', "comment", "suelto").end(), "UNREADABLE");
		rejects(tar().entry('x', "pax", "999 path=a\n".getBytes(UTF_8)).file("a", "x").end(), "UNREADABLE");
		rejects(tar().entry('x', "pax", "sin largo".getBytes(UTF_8)).file("a", "x").end(), "UNREADABLE");
	}

	@Test
	void un_archivo_cortado_o_con_el_encabezado_roto_no_entra() {
		byte[] cut = tar().file("a", "x").unfinished();
		rejects(cut, "UNREADABLE");
		rejects(tar().entry('0', ROOT + "a", new byte[10], 4000).end(), "UNREADABLE");
		rejects(NOTHING, "UNREADABLE");

		byte[] changed = tar().file("a", "x").end();
		changed[ROOT.length()] = 'b';
		rejects(changed, "UNREADABLE");
		rejects(tar().entry('5', ROOT + "d/", new byte[1]).end(), "UNREADABLE");
	}

	@Test
	void solo_el_formato_posix() {
		byte[] archive = tar().file("a", "x").end();

		rejects(Tar.withMagic(archive, "ustar  "), "UNREADABLE");
		rejects(Tar.withMagic(archive, ""), "UNREADABLE");
	}

	@Test
	void el_final_son_dos_bloques_de_ceros() {
		byte[] body = tar().file("a", "x").unfinished();
		byte[] one = Arrays.copyOf(body, body.length + 512);
		byte[] garbage = Arrays.copyOf(body, body.length + 1024);
		garbage[body.length + 512] = 'x';

		rejects(one, "UNREADABLE");
		rejects(garbage, "UNREADABLE");
	}

	@Test
	void un_gzip_no_se_descomprime() throws IOException {
		ByteArrayOutputStream bomb = new ByteArrayOutputStream();
		try (GZIPOutputStream gzip = new GZIPOutputStream(bomb)) {
			gzip.write(new byte[60 * 1024 * 1024]);
		}

		rejects(bomb.toByteArray(), "UNREADABLE");
	}
}
