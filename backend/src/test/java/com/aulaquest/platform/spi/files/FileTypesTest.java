package com.aulaquest.platform.spi.files;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import com.aulaquest.platform.spi.error.ProblemException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FileTypesTest {

	private static final String OFFICE = "application/vnd.openxmlformats-officedocument.";
	private static final String REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships/";
	private static final String RELS = "application/vnd.openxmlformats-package.relationships+xml";

	@TempDir
	Path dir;

	@Test
	void acepta_cada_tipo_de_la_lista_por_su_contenido() throws IOException {
		assertThat(check("Apunte de Álgebra.PDF", bytes("%PDF-1.7\n..."))).isEqualTo(FileType.PDF);
		assertThat(check("foto.png", bytes(0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0))).isEqualTo(FileType.PNG);
		for (String name : List.of("foto.jpg", "foto.jpeg")) {
			assertThat(check(name, bytes(0xFF, 0xD8, 0xFF, 0xE0))).isEqualTo(FileType.JPEG);
		}
		assertThat(check("foto.webp", bytes("RIFF0000WEBPVP8 "))).isEqualTo(FileType.WEBP);
		Path text = bytes("\uFEFFaño;nota\r\n1;\t10\n".getBytes(StandardCharsets.UTF_8));
		assertThat(check("notas.csv", text)).isEqualTo(FileType.CSV);
		assertThat(check("leeme.txt", text)).isEqualTo(FileType.TXT);
		assertThat(check("guia.md", text)).isEqualTo(FileType.MARKDOWN);
		assertThat(check("guia.docx", zip(word()))).isEqualTo(FileType.DOCX);
		assertThat(check("notas.xlsx", zip(document("xl/workbook.xml", "spreadsheetml.sheet.main+xml"))))
				.isEqualTo(FileType.XLSX);
		assertThat(check("clase.pptx", zip(document("ppt/presentation.xml", "presentationml.presentation.main+xml"))))
				.isEqualTo(FileType.PPTX);
	}

	@Test
	void lo_que_no_es_lo_que_dice_su_extension_o_no_esta_en_la_lista_se_rechaza() throws IOException {
		rejected("apunte.pdf", bytes("<!DOCTYPE html><script>alert(1)</script>"));
		rejected("foto.png", bytes("<svg xmlns='http://www.w3.org/2000/svg' onload='alert(1)'/>"));
		rejected("guia.docx", zip(new LinkedHashMap<>(Map.of("cualquiera.txt", "hola"))));
		rejected("foto.png", bytes("%PDF-1.7"));
		rejected("guia.docx", bytes("no es un zip"));
		rejected("guia.docx", bytes('P', 'K', 3, 4, 'r', 'o', 't', 'o'));
		rejected("notas.xlsx", zip(word()));
		for (String name : List.of("pagina.html", "dibujo.svg", "viejo.doc", "macros.docm", "programa.exe", "pdf",
				"apunte.pdf ", "apunte.")) {
			rejected(name, bytes("%PDF-1.7"));
		}
		assertThatThrownBy(() -> FileTypes.check(null, dir)).isInstanceOf(ProblemException.class);
	}

	@Test
	void un_texto_con_nulos_con_controles_vacio_o_que_no_es_utf8_se_rechaza() throws IOException {
		for (Path bad : List.of(bytes('h', 'o', 0, 'a'), bytes('a', 0x1B, '[', '2', 'J'), bytes(0xC3, 0x28),
				bytes('a', 0xF1, 'o'), bytes(""))) {
			rejected("notas.txt", bad);
		}
	}

	@Test
	void un_office_con_macros_objetos_o_datos_de_afuera_se_rechaza() throws IOException {
		var vba = "application/vnd.ms-office.vbaProject";
		rejected("guia.docx", zip(with(word(), "word/vbaProject.bin", vba)));
		// Con el principal de un documento con macros, aunque se llame .docx.
		var macro = word();
		macro.put("[Content_Types].xml", macro.get("[Content_Types].xml").replace(
				OFFICE + "wordprocessingml.document.main+xml", "application/vnd.ms-word.document.macroEnabled.main+xml"));
		rejected("guia.docx", zip(macro));
		for (String type : List.of("application/vnd.ms-office.activeX+xml", "application/vnd.ms-excel.macrosheet+xml",
				OFFICE + "oleObject", OFFICE + "spreadsheetml.externalLink+xml",
				OFFICE + "spreadsheetml.connections+xml", OFFICE + "presentationml.slideshow.main+xml",
				"text/html")) {
			rejected("guia.docx", zip(with(word(), "word/extra.bin", type)));
		}
		var undeclared = word();
		undeclared.put("word/oculto.exe", "MZ");
		rejected("guia.docx", zip(undeclared));
		var template = word();
		template.put("word/_rels/settings.xml.rels", relationship("attachedTemplate", "External"));
		rejected("guia.docx", zip(template));
		var link = word();
		link.put("word/_rels/document.xml.rels", relationship("hyperlink", "External"));
		assertThat(check("guia.docx", zip(link))).isEqualTo(FileType.DOCX);
		var entity = word();
		entity.put("word/_rels/document.xml.rels", "<!DOCTYPE r [<!ENTITY a 'b'>]><Relationships/>");
		rejected("guia.docx", zip(entity));
		rejected("guia.docx", zip(with(word(), "../fuera.xml", "application/xml")));
	}

	@Test
	void un_zip_que_se_infla_o_con_demasiadas_entradas_se_rechaza() throws IOException {
		Path bomb = dir.resolve("bomba");
		try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(bomb))) {
			write(out, word());
			out.putNextEntry(new ZipEntry("word/media/imagen.png"));
			byte[] zeros = new byte[1024 * 1024];
			for (long written = 0; written <= OfficeDocument.MAX_UNCOMPRESSED; written += zeros.length) {
				out.write(zeros);
			}
		}
		assertThat(Files.size(bomb)).isLessThan(1024 * 1024);
		rejected("guia.docx", bomb);

		var many = word();
		for (int i = 0; i < OfficeDocument.MAX_ENTRIES; i++) {
			many.put("word/p" + i + ".xml", "<a/>");
		}
		rejected("guia.docx", zip(many));

		var huge = word();
		huge.put("word/_rels/document.xml.rels",
				"<Relationships>" + " ".repeat(OfficeDocument.MAX_XML) + "</Relationships>");
		rejected("guia.docx", zip(huge));
	}

	private FileType check(String name, Path content) {
		return FileTypes.check(name, content);
	}

	private void rejected(String name, Path content) {
		assertThatThrownBy(() -> check(name, content)).as(name).isInstanceOfSatisfying(ProblemException.class,
				problem -> assertThat(problem.type()).isEqualTo(FileProblem.FILE_TYPE_NOT_ALLOWED));
	}

	private Path bytes(String content) throws IOException {
		return bytes(content.getBytes(StandardCharsets.ISO_8859_1));
	}

	private Path bytes(int... content) throws IOException {
		byte[] raw = new byte[content.length];
		for (int i = 0; i < content.length; i++) {
			raw[i] = (byte) content[i];
		}
		return bytes(raw);
	}

	private Path bytes(byte[] content) throws IOException {
		return Files.write(Files.createTempFile(dir, "a", ""), content);
	}

	/** Las partes que un Word real trae, con sus tipos. */
	private static Map<String, String> word() {
		Map<String, String> parts = document("word/document.xml", "wordprocessingml.document.main+xml");
		parts = with(parts, "word/styles.xml", OFFICE + "wordprocessingml.styles+xml");
		parts = with(parts, "docProps/core.xml", "application/vnd.openxmlformats-package.core-properties+xml");
		parts.put("word/media/image1.png", "png");
		return parts;
	}

	private static Map<String, String> document(String mainPart, String mainType) {
		Map<String, String> parts = new LinkedHashMap<>();
		parts.put("[Content_Types].xml", "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
				+ "<Default Extension=\"rels\" ContentType=\"" + RELS + "\"/>"
				+ "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
				+ "<Default Extension=\"png\" ContentType=\"image/png\"/>"
				+ "<Override PartName=\"/" + mainPart + "\" ContentType=\"" + OFFICE + mainType + "\"/></Types>");
		parts.put("_rels/.rels", relationship("officeDocument", null));
		parts.put(mainPart, "<document/>");
		return parts;
	}

	private static Map<String, String> with(Map<String, String> parts, String name, String type) {
		parts.put("[Content_Types].xml", parts.get("[Content_Types].xml").replace("</Types>",
				"<Override PartName=\"/" + name + "\" ContentType=\"" + type + "\"/></Types>"));
		parts.put(name, "<a/>");
		return parts;
	}

	private static String relationship(String type, String mode) {
		return "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
				+ "<Relationship Id=\"r1\" Type=\"" + REL + type + "\" Target=\"https://ejemplo.test/x\""
				+ (mode == null ? "" : " TargetMode=\"" + mode + "\"") + "/></Relationships>";
	}

	private Path zip(Map<String, String> parts) throws IOException {
		Path file = Files.createTempFile(dir, "z", "");
		try (OutputStream raw = Files.newOutputStream(file); ZipOutputStream out = new ZipOutputStream(raw)) {
			write(out, parts);
		}
		return file;
	}

	private static void write(ZipOutputStream out, Map<String, String> parts) throws IOException {
		for (var part : parts.entrySet()) {
			out.putNextEntry(new ZipEntry(part.getKey()));
			out.write(part.getValue().getBytes(StandardCharsets.UTF_8));
			out.closeEntry();
		}
	}
}
