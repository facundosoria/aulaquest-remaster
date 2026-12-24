package com.aulaquest.platform.spi.files;

import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Un DOCX, XLSX o PPTX sin nada que ejecute: <b>cada</b> parte del ZIP tiene que ser de un tipo de contenido de la
 * lista, y la única relación que puede apuntar afuera del documento es un hipervínculo. Con eso quedan afuera las
 * macros, ActiveX, los objetos OLE, las plantillas remotas y los enlaces a datos de otros archivos.
 *
 * <p>Nada se confía a lo que el ZIP declara de sí mismo: el tamaño se cuenta descomprimiendo, con tope.
 */
final class OfficeDocument {

	static final int MAX_ENTRIES = 5_000;
	static final long MAX_UNCOMPRESSED = 200L * 1024 * 1024;
	/** Las partes que se leen a memoria: el índice de tipos y las relaciones. */
	static final int MAX_XML = 4 * 1024 * 1024;

	private static final String CONTENT_TYPES = "[content_types].xml";
	private static final String RELATIONSHIPS = "application/vnd.openxmlformats-package.relationships+xml";
	private static final String OFFICE = "application/vnd.openxmlformats-officedocument.";

	private static final Set<String> HYPERLINKS = Set.of(
			"http://schemas.openxmlformats.org/officeDocument/2006/relationships/hyperlink",
			"http://purl.oclc.org/ooxml/officeDocument/relationships/hyperlink");

	/** Fuera de los XML de Office: lo demás que un documento sin código trae. En minúsculas. */
	private static final Set<String> OTHER_PARTS = Set.of(RELATIONSHIPS, "application/xml", "text/xml",
			"application/vnd.openxmlformats-package.core-properties+xml", "application/inkml+xml",
			OFFICE + "vmldrawing", OFFICE + "obfuscatedfont", OFFICE + "spreadsheetml.printersettings",
			OFFICE + "presentationml.printersettings", OFFICE + "wordprocessingml.printersettings",
			// La planilla incrustada de un gráfico.
			OFFICE + "spreadsheetml.sheet",
			"application/x-fontdata", "application/x-font-ttf",
			"image/png", "image/jpeg", "image/jpg", "image/gif", "image/bmp", "image/tiff", "image/svg+xml",
			"image/x-emf", "image/x-wmf", "image/webp",
			"audio/mpeg", "audio/mp4", "audio/wav", "audio/x-wav", "video/mp4",
			"application/vnd.ms-office.chartstyle+xml", "application/vnd.ms-office.chartcolorstyle+xml",
			"application/vnd.ms-office.chartex+xml", "application/vnd.ms-office.drawingml.diagramdrawing+xml",
			"application/vnd.ms-word.styleswitheffects+xml", "application/vnd.ms-excel.person+xml",
			"application/vnd.ms-excel.threadedcomments+xml", "application/vnd.ms-excel.slicer+xml",
			"application/vnd.ms-excel.slicercache+xml", "application/vnd.ms-excel.timeline+xml",
			"application/vnd.ms-excel.timelinecache+xml", "application/vnd.ms-excel.namedsheetviews+xml",
			"application/vnd.ms-excel.rdrichvalue+xml", "application/vnd.ms-excel.rdrichvaluestructure+xml",
			"application/vnd.ms-excel.rdrichvaluetypes+xml", "application/vnd.ms-excel.richvaluerel+xml",
			"application/vnd.ms-powerpoint.changesinfo+xml", "application/vnd.ms-powerpoint.revisioninfo+xml",
			"application/vnd.ms-powerpoint.comments+xml", "application/vnd.ms-powerpoint.authors+xml");

	/** XML de Office que traen datos de afuera o los piden (DDE, consultas): no están permitidos. */
	private static final Set<String> EXTERNAL_DATA = Set.of(OFFICE + "spreadsheetml.externallink+xml",
			OFFICE + "spreadsheetml.connections+xml", OFFICE + "spreadsheetml.querytable+xml");

	private OfficeDocument() {
	}

	static boolean is(FileType type, Path content) throws IOException {
		String main = switch (type) {
			case DOCX -> OFFICE + "wordprocessingml.document.main+xml";
			case XLSX -> OFFICE + "spreadsheetml.sheet.main+xml";
			case PPTX -> OFFICE + "presentationml.presentation.main+xml";
			default -> throw new IllegalArgumentException(type.name());
		};
		try (ZipFile zip = new ZipFile(content.toFile())) {
			Map<String, ZipEntry> parts = parts(zip);
			ZipEntry index = parts == null ? null : parts.remove(CONTENT_TYPES);
			if (index == null) {
				return false;
			}
			Budget budget = new Budget();
			Types types = types(budget.read(zip, index));
			if (types == null || parts.keySet().stream().noneMatch(name -> main.equals(types.of(name)))) {
				return false;
			}
			for (var part : parts.entrySet()) {
				String declared = types.of(part.getKey());
				boolean relationships = part.getKey().endsWith(".rels");
				if (declared == null || !isAllowed(declared, main) || relationships != RELATIONSHIPS.equals(declared)) {
					return false;
				}
				if (relationships) {
					if (!onlyHyperlinksGoOutside(budget.read(zip, part.getValue()))) {
						return false;
					}
				}
				else {
					budget.drain(zip, part.getValue());
				}
			}
			return true;
		}
		catch (ZipException | EOFException | TooBig broken) {
			return false;
		}
	}

	/** Las entradas por nombre en minúsculas, o {@code null} si hay demasiadas, repetidas o con un nombre raro. */
	private static Map<String, ZipEntry> parts(ZipFile zip) {
		if (zip.size() > MAX_ENTRIES) {
			return null;
		}
		Map<String, ZipEntry> parts = new HashMap<>();
		for (ZipEntry entry : Collections.list(zip.entries())) {
			String name = entry.getName().toLowerCase(Locale.ROOT);
			if (name.startsWith("/") || name.contains("\\") || List.of(name.split("/")).contains("..")) {
				return null;
			}
			if (!entry.isDirectory() && parts.put(name, entry) != null) {
				return null;
			}
		}
		return parts;
	}

	private static boolean isAllowed(String declared, String main) {
		if (declared.startsWith(OFFICE) && declared.endsWith("+xml")) {
			// De los principales, solo el de la extensión: ni plantillas ni presentaciones que arrancan solas.
			return !EXTERNAL_DATA.contains(declared) && (!declared.endsWith(".main+xml") || declared.equals(main));
		}
		return OTHER_PARTS.contains(declared);
	}

	private record Types(Map<String, String> byExtension, Map<String, String> byPart) {

		String of(String part) {
			String declared = byPart.get(part);
			return declared != null ? declared : byExtension.get(part.substring(part.lastIndexOf('.') + 1));
		}
	}

	private static Types types(Element root) {
		if (root == null) {
			return null;
		}
		Map<String, String> byExtension = new HashMap<>();
		Map<String, String> byPart = new HashMap<>();
		for (Element element : children(root)) {
			String declared = element.getAttribute("ContentType").toLowerCase(Locale.ROOT);
			String previous = switch (element.getLocalName()) {
				case "Default" -> byExtension.put(element.getAttribute("Extension").toLowerCase(Locale.ROOT), declared);
				case "Override" -> byPart.put(
						element.getAttribute("PartName").toLowerCase(Locale.ROOT).replaceFirst("^/", ""), declared);
				default -> "";
			};
			if (previous != null) {
				return null;
			}
		}
		return new Types(byExtension, byPart);
	}

	private static boolean onlyHyperlinksGoOutside(Element root) {
		return root != null && children(root).stream().allMatch(relationship -> {
			String mode = relationship.getAttribute("TargetMode");
			return mode.isEmpty() || mode.equals("Internal") || HYPERLINKS.contains(relationship.getAttribute("Type"));
		});
	}

	private static List<Element> children(Element root) {
		NodeList nodes = root.getElementsByTagNameNS("*", "*");
		List<Element> elements = new ArrayList<>(nodes.getLength());
		for (int i = 0; i < nodes.getLength(); i++) {
			elements.add((Element) nodes.item(i));
		}
		return elements;
	}

	/** Cuánto se lleva descomprimido entre todas las partes. */
	private static final class Budget {

		private long spent;

		/** El elemento raíz de una parte XML, o {@code null} si no se puede leer. Sin DTD ni entidades. */
		Element read(ZipFile zip, ZipEntry entry) throws IOException {
			byte[] xml;
			try (InputStream in = zip.getInputStream(entry)) {
				xml = in.readNBytes(MAX_XML + 1);
			}
			if (xml.length > MAX_XML) {
				throw new TooBig();
			}
			spend(xml.length);
			try {
				DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
				factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
				factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
				factory.setNamespaceAware(true);
				DocumentBuilder builder = factory.newDocumentBuilder();
				// El de fábrica escribe en la salida de error.
				builder.setErrorHandler(new DefaultHandler());
				return builder.parse(new ByteArrayInputStream(xml)).getDocumentElement();
			}
			catch (SAXException unreadable) {
				return null;
			}
			catch (ParserConfigurationException e) {
				throw new IllegalStateException(e);
			}
		}

		void drain(ZipFile zip, ZipEntry entry) throws IOException {
			byte[] block = new byte[64 * 1024];
			try (InputStream in = zip.getInputStream(entry)) {
				for (int read = in.read(block); read >= 0; read = in.read(block)) {
					spend(read);
				}
			}
		}

		private void spend(long bytes) throws TooBig {
			spent += bytes;
			if (spent > MAX_UNCOMPRESSED) {
				throw new TooBig();
			}
		}
	}

	private static final class TooBig extends IOException {
	}
}
