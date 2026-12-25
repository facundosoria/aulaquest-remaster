package com.aulaquest.platform.spi.files;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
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
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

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
	void un_texto_con_nulos_con_controles_o_vacio_se_rechaza() throws IOException {
		for (Path bad : List.of(bytes('h', 'o', 0, 'a'), bytes('a', 0x1B, '[', '2', 'J'), 
				bytes(""))) {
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
			out.write("GIF89a".getBytes(StandardCharsets.US_ASCII));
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

	@Test
	void un_texto_en_windows_1252_entra_con_la_misma_prohibicion_de_controles() throws IOException {
		// "año", el euro y comillas curvas, como los guarda Excel en castellano.
		Path csv = bytes('a', 0xF1, 'o', ';', 0x80, ';', 0x93, 'x', 0x94, '\r', '\n');
		assertThat(check("notas.csv", csv)).isEqualTo(FileType.CSV);
		assertThat(check("notas.txt", csv)).isEqualTo(FileType.TXT);
		// UTF-8 válido con un control de los altos: leído como Windows-1252 parecería texto.
		for (Path control : List.of(bytes(0xC2, 0x9B), bytes(0xC2, 0x85))) {
			rejected("notas.csv", control);
		}
		for (Path bad : List.of(bytes(0xF1, 0), bytes(0xF1, 0x1B), bytes(0xF1, 0x81), bytes(0xF1, 0x9D))) {
			rejected("notas.csv", bad);
		}
	}

	@Test
	void indices_y_relaciones_muy_anidados_o_enormes_se_rechazan_enseguida() throws IOException {
		var nested = word();
		nested.put("word/_rels/z.xml.rels", "<a>".repeat(100_000) + "</a>".repeat(100_000));
		var deeper = word();
		deeper.put("word/_rels/z.xml.rels",
				relationships("<Relationship Type=\"" + REL + "styles\" Target=\"a\"><x/></Relationship>"));
		var many = word();
		String full = relationships(entry(REL + "styles", null, "styles.xml").repeat(5_000));
		for (int i = 0; i <= OfficeDocument.MAX_ELEMENTS / 5_000; i++) {
			many.put("word/_rels/p" + i + ".xml.rels", full);
		}
		var some = word();
		some.put("word/_rels/p.xml.rels", full);
		assertTimeoutPreemptively(Duration.ofSeconds(30), () -> {
			rejected("guia.docx", zip(nested));
			rejected("guia.docx", zip(deeper));
			rejected("guia.docx", zip(many));
			assertThat(check("guia.docx", zip(some))).isEqualTo(FileType.DOCX);
		});
	}

	@Test
	void una_codificacion_que_no_existe_es_un_rechazo_y_no_un_error_del_servidor() throws IOException {
		var parts = word();
		parts.put("word/_rels/z.xml.rels", "<?xml version=\"1.0\" encoding=\"NO-EXISTE\"?><Relationships/>");
		rejected("guia.docx", zip(parts));
	}

	@Test
	void cada_parte_empieza_como_lo_que_dice_ser() throws IOException {
		String ole = "\u00D0\u00CF\u0011\u00E0\u00A1\u00B1";
		for (var hidden : List.of(Map.entry("application/xml", ole), Map.entry("image/png", ole),
				Map.entry("image/png", "MZ\u0090"), Map.entry("application/x-fontdata", "MZ\u0090"),
				Map.entry(OFFICE + "spreadsheetml.printersettings", ole), Map.entry("application/xml", "no es XML"),
				Map.entry("image/png", "no es una imagen"))) {
			var parts = with(word(), "word/extra.bin", hidden.getKey());
			parts.put("word/extra.bin", hidden.getValue());
			rejected("guia.docx", zip(parts));
		}
	}

	@Test
	void solo_valen_las_relaciones_de_la_lista() throws IOException {
		for (String type : List.of("http://schemas.microsoft.com/office/2006/relationships/vbaProject",
				REL + "oleObject", REL + "control", REL + "connections", REL + "aFChunk", REL + "subDocument",
				"http://ejemplo.test/relationships/styles", "styles")) {
			var parts = word();
			parts.put("word/_rels/document.xml.rels", relationships(entry(type, null, "a.xml")));
			rejected("guia.docx", zip(parts));
		}
		var other = word();
		other.put("word/_rels/document.xml.rels", relationships("<Otra Type=\"" + REL + "styles\"/>"));
		rejected("guia.docx", zip(other));
	}

	@Test
	void un_zip_solo_entra_como_el_libro_incrustado() throws IOException {
		var workbook = with(document("xl/workbook.xml", "spreadsheetml.sheet.main+xml"), "xl/vbaProject.bin",
				"application/vnd.ms-office.vbaProject");
		String macros = new String(Files.readAllBytes(zip(workbook)), StandardCharsets.ISO_8859_1);
		for (String type : List.of("application/x-fontdata", OFFICE + "obfuscatedFont",
				OFFICE + "spreadsheetml.printerSettings", OFFICE + "spreadsheetml.customProperty", "video/mp4")) {
			var parts = with(word(), "word/embeddings/libro.bin", type);
			parts.put("word/embeddings/libro.bin", macros);
			parts.put("word/_rels/document.xml.rels", relationships(entry(REL + "package", null, "embeddings/libro.bin")));
			rejected("guia.docx", zip(parts));
		}
		// Con algo delante ya no empieza como un ZIP: igual no puede ser un paquete, que es solo un libro.
		var hidden = with(word(), "word/embeddings/libro.bin", "application/x-fontdata");
		hidden.put("word/embeddings/libro.bin", " " + macros);
		hidden.put("word/_rels/document.xml.rels",
				relationships(entry(REL + "package", null, "embeddings/libro.bin")));
		rejected("guia.docx", zip(hidden));

		var chart = embedding(word(), document("xl/workbook.xml", "spreadsheetml.sheet.main+xml"));
		for (String target : List.of("../embeddings/libro.xlsx", "/word/embeddings/libro.xlsx")) {
			chart.put("word/charts/_rels/chart1.xml.rels", relationships(entry(REL + "package", null, target)));
			assertThat(check("guia.docx", zip(chart))).isEqualTo(FileType.DOCX);
		}
		for (String target : List.of("../embeddings/no-esta.xlsx", "embeddings/libro.xlsx", "../styles.xml")) {
			chart.put("word/charts/_rels/chart1.xml.rels", relationships(entry(REL + "package", null, target)));
			rejected("guia.docx", zip(chart));
		}
	}

	@Test
	void el_indice_y_las_relaciones_juntos_tienen_tope() throws IOException {
		// Cada una entra, y entre todas pasan el tope sin llegar a los elementos.
		String wide = relationships(" ".repeat(OfficeDocument.MAX_XML - 200));
		var parts = word();
		for (int i = 0; i < OfficeDocument.MAX_XML_TOTAL / OfficeDocument.MAX_XML; i++) {
			parts.put("word/_rels/p" + i + ".xml.rels", wide);
		}
		rejected("guia.docx", zip(parts));
		parts.remove("word/_rels/p0.xml.rels");
		assertThat(check("guia.docx", zip(parts))).isEqualTo(FileType.DOCX);
	}

	@Test
	void un_enlace_solo_lleva_a_la_web_a_un_correo_o_adentro_del_documento() throws IOException {
		for (String target : List.of("http://ejemplo.test/a", "HTTPS://ejemplo.test", "mailto:alguien@ejemplo.test",
				"#Unidad2")) {
			assertThat(check("guia.docx", zip(link("External", target)))).isEqualTo(FileType.DOCX);
		}
		assertThat(check("guia.docx", zip(link(null, "#Unidad2")))).isEqualTo(FileType.DOCX);
		for (String target : List.of("javascript:alert(1)", "file://servidor/a.exe", "file:///C:/a.exe",
				"\\\\servidor\\a", "//servidor/a", "otro.xlsx", "../../a.log", "ms-word:ofe|u|x", " http://a", "")) {
			reason("guia.docx", zip(link("External", target)), "blocked-link", "http o https");
			reason("guia.docx", zip(link(null, target)), "blocked-link", "http o https");
		}
	}

	private Map<String, String> link(String mode, String target) {
		var parts = word();
		parts.put("word/_rels/document.xml.rels", relationship("hyperlink", mode, target));
		return parts;
	}

	@Test
	void el_libro_incrustado_de_un_grafico_pasa_por_la_misma_revision() throws IOException {
		var workbook = document("xl/workbook.xml", "spreadsheetml.sheet.main+xml");
		assertThat(check("guia.docx", zip(embedding(word(), workbook)))).isEqualTo(FileType.DOCX);

		var withMacros = with(document("xl/workbook.xml", "spreadsheetml.sheet.main+xml"), "xl/vbaProject.bin",
				"application/vnd.ms-office.vbaProject");
		rejected("guia.docx", zip(embedding(word(), withMacros)));
		// Uno solo: adentro del incrustado no va otro.
		rejected("guia.docx", zip(embedding(word(), embedding(
				document("xl/workbook.xml", "spreadsheetml.sheet.main+xml"), workbook))));
		var broken = with(word(), "word/embeddings/libro.xlsx", OFFICE + "spreadsheetml.sheet");
		broken.put("word/embeddings/libro.xlsx", "PK\u0003\u0004 roto");
		rejected("guia.docx", zip(broken));
		try (var left = Files.list(dir)) {
			assertThat(left.filter(file -> file.getFileName().toString().startsWith("incrustado-"))).isEmpty();
		}
	}

	@Test
	void el_indice_las_entradas_y_el_comienzo_no_admiten_trampas() throws IOException {
		var disguised = word();
		disguised.put("[Content_Types].xml", disguised.get("[Content_Types].xml").replace("</Types>",
				"<Override PartName=\"/word/_rels/settings.xml.rels\" ContentType=\"application/xml\"/></Types>"));
		disguised.put("word/_rels/settings.xml.rels", relationship("attachedTemplate", "External"));
		rejected("guia.docx", zip(disguised));
		rejected("guia.docx", zip(with(word(), "word/relaciones.xml", RELS)));
		var twice = with(word(), "word/a.xml", "application/xml");
		twice.put("word/A.xml", "<a/>");
		rejected("guia.docx", zip(twice));
		rejected("guia.docx", zip(with(word(), "C:/x.xml", "application/xml")));
		// Un ZIP con algo delante se abre igual, pero no empieza como un ZIP.
		byte[] document = Files.readAllBytes(zip(word()));
		byte[] prefixed = new byte[document.length + 4];
		System.arraycopy(document, 0, prefixed, 4, document.length);
		rejected("guia.docx", bytes(prefixed));
		rejected("foto.webp", bytes("RIFF0000WAVEfmt "));
	}

	@Test
	void acepta_las_partes_que_office_agrega_en_versiones_nuevas() throws IOException {
		for (String type : List.of("application/vnd.ms-office.classificationlabels+xml",
				"application/vnd.ms-excel.featurepropertybag+xml", OFFICE + "spreadsheetml.customProperty")) {
			assertThat(check("guia.docx", zip(with(word(), "docMetadata/x.xml", type)))).isEqualTo(FileType.DOCX);
		}
		var photo = with(word(), "word/media/foto.wdp", "image/vnd.ms-photo");
		photo.put("word/media/foto.wdp", "II\u00BC\u0001");
		assertThat(check("guia.docx", zip(photo))).isEqualTo(FileType.DOCX);
	}

	@Test
	void afuera_solo_apuntan_un_enlace_y_la_plantilla_de_un_disco_local() throws IOException {
		for (String target : List.of("file:///C:\\Users\\docente\\plantilla.dotx", "file:///D:/plantillas/a.dotm",
				"file:///C:%5CUsers%5Ca.dot")) {
			assertThat(check("guia.docx", zip(template("External", target)))).isEqualTo(FileType.DOCX);
		}
		for (String target : List.of("https://ejemplo.test/a.dotx", "file://servidor/a.dotx",
				"file:////servidor/a.dotx", "file:///\\\\servidor\\a.dotx", "\\\\servidor\\a.dotx",
				"HTTP://ejemplo.test/a", "file:///etc/a.dotx")) {
			rejected("guia.docx", zip(template("External", target)));
		}
		// Sin decir que es externa, un destino absoluto tampoco entra.
		for (String target : List.of("https://ejemplo.test/a.dotx", "file://servidor/a.dotx", "C:\\a.dotx",
				"//servidor/a.dotx", "\\\\servidor\\a.dotx")) {
			rejected("guia.docx", zip(template(null, target)));
			rejected("guia.docx", zip(template("Internal", target)));
		}
		// Ni un modo que no sea uno de los dos.
		var odd = word();
		odd.put("word/_rels/document.xml.rels", relationship("hyperlink", "external"));
		rejected("guia.docx", zip(odd));
	}

	@Test
	void una_imagen_enlazada_u_otro_libro_se_rechazan_diciendo_por_que() throws IOException {
		var image = word();
		image.put("word/_rels/document.xml.rels", relationship("image", "External"));
		reason("guia.docx", zip(image), "linked-media", "sin vincular");

		var linked = document("xl/workbook.xml", "spreadsheetml.sheet.main+xml");
		linked.put("xl/externalLinks/_rels/externalLink1.xml.rels", relationship("externalLinkPath", "External"));
		reason("notas.xlsx", zip(linked), "external-workbook", "Romper vínculo");
		var part = with(document("xl/workbook.xml", "spreadsheetml.sheet.main+xml"), "xl/externalLinks/link.xml",
				OFFICE + "spreadsheetml.externalLink+xml");
		reason("notas.xlsx", zip(part), "external-workbook", "Romper vínculo");
	}

	private Map<String, String> template(String mode, String target) {
		var parts = word();
		parts.put("word/_rels/settings.xml.rels", relationship("attachedTemplate", mode, target));
		return parts;
	}

	private Map<String, String> embedding(Map<String, String> parts, Map<String, String> workbook) throws IOException {
		var embedded = with(parts, "word/embeddings/libro.xlsx", OFFICE + "spreadsheetml.sheet");
		embedded.put("word/embeddings/libro.xlsx",
				new String(Files.readAllBytes(zip(workbook)), StandardCharsets.ISO_8859_1));
		return embedded;
	}

	private void reason(String name, Path content, String reason, String detail) {
		assertThatThrownBy(() -> check(name, content)).isInstanceOfSatisfying(ProblemException.class, problem -> {
			assertThat(problem.type()).isEqualTo(FileProblem.FILE_TYPE_NOT_ALLOWED);
			assertThat(problem.properties()).containsEntry("reason", reason);
			assertThat(problem.getMessage()).contains(detail);
		});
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
		parts.put("word/media/image1.png", "GIF89a");
		return parts;
	}

	private static Map<String, String> document(String mainPart, String mainType) {
		Map<String, String> parts = new LinkedHashMap<>();
		parts.put("[Content_Types].xml", "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
				+ "<Default Extension=\"rels\" ContentType=\"" + RELS + "\"/>"
				+ "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
				+ "<Default Extension=\"png\" ContentType=\"image/png\"/>"
				+ "<Override PartName=\"/" + mainPart + "\" ContentType=\"" + OFFICE + mainType + "\"/></Types>");
		parts.put("_rels/.rels", relationship("officeDocument", null, mainPart));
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
		return relationship(type, mode, "https://ejemplo.test/x");
	}

	private static String relationship(String type, String mode, String target) {
		return relationships(entry(REL + type, mode, target));
	}

	private static String relationships(String inside) {
		return "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" + inside
				+ "</Relationships>";
	}

	private static String entry(String type, String mode, String target) {
		return "<Relationship Id=\"r1\" Type=\"" + type + "\" Target=\"" + target + "\""
				+ (mode == null ? "" : " TargetMode=\"" + mode + "\"") + "/>";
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
			// Un byte por carácter: así una parte puede empezar con bytes que no son texto.
			out.write(part.getValue().getBytes(StandardCharsets.ISO_8859_1));
			out.closeEntry();
		}
	}
}
