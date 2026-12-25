package com.aulaquest.platform.spi.files;

import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import com.aulaquest.platform.spi.error.ProblemException;

/**
 * Un DOCX, XLSX o PPTX sin nada que ejecute, por lista de lo permitido en tres lugares: <b>cada</b> parte del ZIP es de
 * un tipo de contenido de la lista y empieza como ese tipo, cada relación es de un tipo de la lista, y afuera del
 * documento solo pueden apuntar un hipervínculo y la plantilla de un disco local. Con eso quedan afuera las macros,
 * ActiveX, los objetos OLE, las plantillas remotas y los enlaces a imágenes o datos de otros archivos.
 *
 * <p>Lo que el ZIP declara de sí mismo no alcanza: el tipo de una parte lo escribe quien arma el archivo, así que se
 * miran sus primeros bytes, y el tamaño se cuenta descomprimiendo, con tope. El libro incrustado de un gráfico pasa por
 * esta misma revisión.
 */
final class OfficeDocument {

	static final int MAX_ENTRIES = 5_000;
	static final long MAX_UNCOMPRESSED = 200L * 1024 * 1024;
	/** Las partes que se leen a memoria: el índice de tipos y las relaciones. */
	static final int MAX_XML = 1024 * 1024;
	/** Todos juntos: en un documento común suman menos de 100 KB. */
	static final int MAX_XML_TOTAL = 4 * 1024 * 1024;
	/** Elementos de todos los índices y relaciones juntos, y cuánto pueden anidarse. */
	static final int MAX_ELEMENTS = 50_000;
	private static final int MAX_DEPTH = 2;

	private static final String CONTENT_TYPES = "[content_types].xml";
	private static final String RELATIONSHIPS = "application/vnd.openxmlformats-package.relationships+xml";
	private static final String OFFICE = "application/vnd.openxmlformats-officedocument.";
	private static final String WORKBOOK = OFFICE + "spreadsheetml.sheet";

	/** De dónde puede ser el tipo de una relación: lo que sigue es su nombre, que tiene que estar en la lista. */
	private static final Pattern RELATIONSHIP_TYPE = Pattern.compile("http://(?:"
			+ "schemas\\.openxmlformats\\.org/office[Dd]ocument/2006/relationships(?:/metadata)?"
			+ "|schemas\\.openxmlformats\\.org/package/2006/relationships/metadata"
			+ "|purl\\.oclc\\.org/ooxml/officeDocument/relationships(?:/metadata)?"
			+ "|schemas\\.microsoft\\.com/office/20[0-9]{2}(?:/[0-9]{2})?/relationships"
			+ ")/([A-Za-z0-9-]+)");

	/** En minúsculas. No están las de macros, objetos, controles, conexiones, consultas ni trozos de otro formato. */
	private static final Set<String> RELATIONSHIP_NAMES = Stream.of("officeDocument", "core-properties",
			"coreProperties", "extended-properties", "extendedProperties", "custom-properties", "customProperties",
			"customProperty", "customXml", "customXmlProps", "thumbnail", "classificationlabels", "hyperlink",
			"attachedTemplate", "image", "hdphoto", "media", "audio", "video", "package", "theme", "themeOverride",
			"styles", "stylesWithEffects", "stylesWithtEffects", "settings", "webSettings", "fontTable", "font",
			"numbering", "header", "footer", "footnotes", "endnotes", "glossaryDocument", "comments", "commentAuthors",
			"commentsExtended", "commentsIds", "commentsExtensible", "people", "person", "authors", "threadedComment",
			"chart", "chartEx", "chartStyle", "chartColorStyle", "chartUserShapes", "chartsheet", "drawing",
			"vmlDrawing", "diagramColors", "diagramData", "diagramLayout", "diagramQuickStyle", "diagramDrawing",
			"worksheet", "sharedStrings", "calcChain", "printerSettings", "table", "tableSingleCells", "tableStyles",
			"pivotCacheDefinition", "pivotCacheRecords", "pivotTable", "slicer", "slicerCache", "timeline",
			"timelineCache", "sheetMetadata", "volatileDependencies", "xmlMaps", "revisionHeaders", "revisionLog",
			"usernames", "namedSheetView", "rdRichValue", "rdRichValueStructure", "rdRichValueTypes", "richValueRel",
			"FeaturePropertyBag", "slide", "slideLayout", "slideMaster", "slideUpdateInfo", "notesMaster", "notesSlide",
			"handoutMaster", "presProps", "viewProps", "tags", "revisionInfo", "changesInfo")
			.map(name -> name.toLowerCase(Locale.ROOT)).collect(Collectors.toUnmodifiableSet());

	/** Lo único a donde puede llevar un enlace que sale del documento. */
	private static final List<String> LINK_STARTS = List.of("http://", "https://", "mailto:", "#");

	/** La plantilla propia que Word anota: un archivo de una unidad del equipo, nunca un servidor. */
	private static final Pattern LOCAL_TEMPLATE = Pattern.compile("file:///[A-Za-z]:(?:/|\\\\|%5[Cc]).*");

	/** Fuera de los XML de Office: lo demás que un documento sin código trae. En minúsculas. */
	private static final Set<String> OTHER_PARTS = Set.of(RELATIONSHIPS, "application/xml", "text/xml",
			"application/vnd.openxmlformats-package.core-properties+xml", "application/inkml+xml",
			OFFICE + "vmldrawing", OFFICE + "obfuscatedfont", OFFICE + "spreadsheetml.printersettings",
			OFFICE + "presentationml.printersettings", OFFICE + "wordprocessingml.printersettings",
			// La planilla incrustada de un gráfico, que se revisa entera.
			WORKBOOK, OFFICE + "spreadsheetml.customproperty", "image/vnd.ms-photo",
			"application/vnd.ms-office.classificationlabels+xml", "application/vnd.ms-excel.featurepropertybag+xml",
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

	/**
	 * @return si es un documento de ese tipo sin nada de lo que no se acepta
	 * @throws ProblemException cuando hay algo que quien sube puede arreglar: dice qué y cómo
	 */
	static boolean is(FileType type, Path content) throws IOException {
		String main = switch (type) {
			case DOCX -> OFFICE + "wordprocessingml.document.main+xml";
			case XLSX -> OFFICE + "spreadsheetml.sheet.main+xml";
			case PPTX -> OFFICE + "presentationml.presentation.main+xml";
			default -> throw new IllegalArgumentException(type.name());
		};
		try {
			return check(main, content, new Budget(), false);
		}
		catch (ZipException | EOFException | TooBig broken) {
			return false;
		}
	}

	private static boolean check(String main, Path content, Budget budget, boolean embedded) throws IOException {
		try (ZipFile zip = new ZipFile(content.toFile())) {
			Map<String, ZipEntry> parts = parts(zip);
			ZipEntry index = parts == null ? null : parts.remove(CONTENT_TYPES);
			if (index == null) {
				return false;
			}
			budget.entries(zip.size());
			Types types = types(budget.xml(zip, index, "Types"));
			if (types == null || parts.keySet().stream().noneMatch(name -> main.equals(types.of(name)))) {
				return false;
			}
			for (var part : parts.entrySet()) {
				String declared = types.of(part.getKey());
				boolean relationships = part.getKey().endsWith(".rels");
				if (declared != null && declared.equals(OFFICE + "spreadsheetml.externallink+xml")) {
					throw otherWorkbook();
				}
				if (declared == null || !isAllowed(declared, main) || relationships != RELATIONSHIPS.equals(declared)) {
					return false;
				}
				if (relationships) {
					// De dónde salen las rutas relativas: la carpeta de la parte dueña de estas relaciones.
					String base = part.getKey().substring(0, Math.max(0, part.getKey().lastIndexOf("_rels/")));
					Predicate<String> workbook = target -> {
						String name = resolve(base, target);
						return parts.containsKey(name) && WORKBOOK.equals(types.of(name));
					};
					if (!allowedRelationships(budget.xml(zip, part.getValue(), "Relationships"), workbook)) {
						return false;
					}
				}
				else if (declared.equals(WORKBOOK)) {
					// Un solo nivel: adentro de un libro incrustado no va otro.
					if (embedded || !embeddedWorkbook(zip, part.getValue(), content, budget)) {
						return false;
					}
				}
				else if (!startsAs(declared, budget.drain(zip, part.getValue(), OutputStream.nullOutputStream()))) {
					return false;
				}
			}
			return true;
		}
	}

	/** El libro se copia al lado del documento (la carpeta temporal de quien sube), se revisa y se borra. */
	private static boolean embeddedWorkbook(ZipFile zip, ZipEntry entry, Path content, Budget budget)
			throws IOException {
		Path copy = Files.createTempFile(content.toAbsolutePath().getParent(), "incrustado-", "");
		try {
			byte[] head;
			try (OutputStream out = Files.newOutputStream(copy)) {
				head = budget.drain(zip, entry, out);
			}
			return isZip(head) && check(OFFICE + "spreadsheetml.sheet.main+xml", copy, budget, true);
		}
		finally {
			Files.deleteIfExists(copy);
		}
	}

	private static boolean isZip(byte[] head) {
		return begins(head, 'P', 'K', 3, 4);
	}

	/**
	 * Ninguna parte empieza como un documento OLE, un ejecutable o un ZIP (el libro incrustado, que sí lo es, no pasa
	 * por acá); los XML y las imágenes, como lo que son.
	 */
	private static boolean startsAs(String declared, byte[] head) {
		if (begins(head, 0xD0, 0xCF, 0x11, 0xE0) || begins(head, 'M', 'Z') || isZip(head)) {
			return false;
		}
		if (head.length == 0) {
			return true;
		}
		if (declared.endsWith("+xml") || declared.endsWith("/xml") || declared.equals(OFFICE + "vmldrawing")) {
			return isXml(head);
		}
		// Las imágenes, con cualquiera de las firmas: Office guarda un JPEG llamado .png sin avisar.
		return !declared.startsWith("image/") || isImage(head);
	}

	private static boolean isXml(byte[] head) {
		int at = begins(head, 0xEF, 0xBB, 0xBF) ? 3 : begins(head, 0xFF, 0xFE) || begins(head, 0xFE, 0xFF) ? 2 : 0;
		while (at < head.length && (head[at] == 0 || head[at] == ' ' || head[at] == '\t' || head[at] == '\r'
				|| head[at] == '\n')) {
			at++;
		}
		return at < head.length && head[at] == '<';
	}

	/** PNG, JPEG, GIF, BMP, TIFF, JPEG XR, WEBP, EMF, WMF, SVG y los EMF o WMF comprimidos. */
	private static boolean isImage(byte[] head) {
		return begins(head, 0x89, 'P', 'N', 'G') || begins(head, 0xFF, 0xD8, 0xFF) || begins(head, 'G', 'I', 'F', '8')
				|| begins(head, 'B', 'M') || begins(head, 'I', 'I', 42, 0) || begins(head, 'M', 'M', 0, 42)
				|| begins(head, 'I', 'I', 0xBC) || begins(head, 'R', 'I', 'F', 'F') || begins(head, 1, 0, 0, 0)
				|| begins(head, 0xD7, 0xCD, 0xC6, 0x9A) || begins(head, 1, 0, 9, 0) || begins(head, 2, 0, 9, 0)
				|| begins(head, 0x1F, 0x8B) || isXml(head);
	}

	private static boolean begins(byte[] head, int... expected) {
		if (head.length < expected.length) {
			return false;
		}
		for (int i = 0; i < expected.length; i++) {
			if (head[i] != (byte) expected[i]) {
				return false;
			}
		}
		return true;
	}

	/** Las entradas por nombre en minúsculas, o {@code null} si hay demasiadas, repetidas o con un nombre raro. */
	private static Map<String, ZipEntry> parts(ZipFile zip) {
		if (zip.size() > MAX_ENTRIES) {
			return null;
		}
		Map<String, ZipEntry> parts = new HashMap<>();
		for (ZipEntry entry : Collections.list(zip.entries())) {
			String name = entry.getName().toLowerCase(Locale.ROOT);
			if (name.startsWith("/") || name.contains("\\") || name.contains(":") || List.of(name.split("/")).contains("..")) {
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

	private static Types types(List<Map<String, String>> elements) {
		if (elements == null) {
			return null;
		}
		Map<String, String> byExtension = new HashMap<>();
		Map<String, String> byPart = new HashMap<>();
		for (Map<String, String> element : elements) {
			String declared = element.getOrDefault("ContentType", "").toLowerCase(Locale.ROOT);
			String previous = switch (element.get("")) {
				case "Default" -> byExtension.put(element.getOrDefault("Extension", "").toLowerCase(Locale.ROOT),
						declared);
				case "Override" -> byPart.put(element.getOrDefault("PartName", "").toLowerCase(Locale.ROOT)
						.replaceFirst("^/", ""), declared);
				default -> "";
			};
			if (previous != null) {
				return null;
			}
		}
		return new Types(byExtension, byPart);
	}

	/** El nombre de la parte a la que apunta una ruta interna, en minúsculas como las entradas. */
	private static String resolve(String base, String target) {
		String path = target.startsWith("/") ? target.substring(1) : base + target;
		Deque<String> segments = new ArrayDeque<>();
		for (String segment : path.toLowerCase(Locale.ROOT).split("/")) {
			if (segment.equals("..")) {
				segments.pollLast();
			}
			else if (!segment.equals(".")) {
				segments.addLast(segment);
			}
		}
		return String.join("/", segments);
	}

	private static boolean allowedRelationships(List<Map<String, String>> relationships, Predicate<String> workbook) {
		return relationships != null
				&& relationships.stream().allMatch(relationship -> isAllowedRelationship(relationship, workbook));
	}

	private static boolean isAllowedRelationship(Map<String, String> relationship, Predicate<String> workbook) {
		if (!relationship.get("").equals("Relationship")) {
			return false;
		}
		var type = RELATIONSHIP_TYPE.matcher(relationship.getOrDefault("Type", ""));
		String name = type.matches() ? type.group(1).toLowerCase(Locale.ROOT) : "";
		String mode = relationship.getOrDefault("TargetMode", "");
		String target = relationship.getOrDefault("Target", "");
		if (name.startsWith("externallink")) {
			throw otherWorkbook();
		}
		if (!RELATIONSHIP_NAMES.contains(name)) {
			return false;
		}
		if (name.equals("hyperlink")) {
			return isAllowedLink(mode, target);
		}
		if (mode.isEmpty() || mode.equals("Internal")) {
			// Un paquete metido adentro es solo el libro de un gráfico, que se revisa entero.
			if (name.equals("package") && !workbook.test(target)) {
				return false;
			}
			// Adentro del documento se apunta con una ruta: ni esquema, ni unidad, ni servidor.
			int colon = target.indexOf(':');
			return !target.startsWith("//") && !target.startsWith("\\")
					&& (colon < 0 || target.substring(0, colon).contains("/")
							|| target.substring(0, colon).contains("#"));
		}
		if (!mode.equals("External")) {
			return false;
		}
		return switch (name) {
			case "attachedtemplate" -> LOCAL_TEMPLATE.matcher(target).matches();
			case "image", "hdphoto", "media", "audio", "video" -> throw linkedMedia();
			default -> false;
		};
	}

	/** Un relativo o {@code \\\\servidor} no trae esquema: por eso tiene que empezar con uno de la lista. */
	private static boolean isAllowedLink(String mode, String target) {
		String start = target.toLowerCase(Locale.ROOT);
		boolean knownMode = mode.isEmpty() || mode.equals("Internal") || mode.equals("External");
		if (knownMode && LINK_STARTS.stream().anyMatch(start::startsWith)) {
			return true;
		}
		throw rejected("blocked-link", "El documento tiene un enlace que no es web ni de correo: a un archivo, a otra "
				+ "carpeta o a un servidor. Quitalo o cambialo por una dirección http o https, y volvé a subirlo.");
	}

	private static ProblemException linkedMedia() {
		return rejected("linked-media", "El documento tiene imágenes, audios o videos enlazados a otro lugar. "
				+ "Insertalos dentro del documento, sin vincular, y volvé a subirlo.");
	}

	private static ProblemException otherWorkbook() {
		return rejected("external-workbook", "La planilla tiene referencias a otro libro. En Excel: Datos, Editar "
				+ "vínculos, Romper vínculo. Guardala y volvé a subirla.");
	}

	private static ProblemException rejected(String reason, String detail) {
		return new ProblemException(FileProblem.FILE_TYPE_NOT_ALLOWED, detail, Map.of("reason", reason));
	}

	/** Cuánto se lleva leído del documento, contando el libro incrustado. */
	private static final class Budget {

		private long spent;
		private long indexBytes;
		private long entries;
		private int elements;

		void entries(int more) throws TooBig {
			entries += more;
			if (entries > MAX_ENTRIES) {
				throw new TooBig();
			}
		}

		/**
		 * Los elementos de adentro de la raíz, cada uno con sus atributos sin prefijo y su nombre en la clave vacía; o
		 * {@code null} si no se puede leer o la raíz es otra. Se lee de corrido, sin armar el árbol, sin DTD y sin
		 * pasar de {@value #MAX_DEPTH} niveles.
		 */
		List<Map<String, String>> xml(ZipFile zip, ZipEntry entry, String root) throws IOException {
			byte[] bytes;
			try (InputStream in = zip.getInputStream(entry)) {
				bytes = in.readNBytes(MAX_XML + 1);
			}
			indexBytes += bytes.length;
			if (bytes.length > MAX_XML || indexBytes > MAX_XML_TOTAL) {
				throw new TooBig();
			}
			spend(bytes.length);
			XMLInputFactory factory = XMLInputFactory.newFactory();
			factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
			factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
			List<Map<String, String>> found = new ArrayList<>();
			try {
				XMLStreamReader reader = factory.createXMLStreamReader(new ByteArrayInputStream(bytes));
				int depth = 0;
				while (reader.hasNext()) {
					int event = reader.next();
					if (event == XMLStreamConstants.DTD) {
						return null;
					}
					if (event == XMLStreamConstants.END_ELEMENT) {
						depth--;
					}
					if (event != XMLStreamConstants.START_ELEMENT) {
						continue;
					}
					if (++depth > MAX_DEPTH || ++elements > MAX_ELEMENTS
							|| depth == 1 && !reader.getLocalName().equals(root)) {
						return null;
					}
					if (depth == 2) {
						Map<String, String> element = new HashMap<>();
						for (int i = 0; i < reader.getAttributeCount(); i++) {
							if (reader.getAttributePrefix(i) == null || reader.getAttributePrefix(i).isEmpty()) {
								element.put(reader.getAttributeLocalName(i), reader.getAttributeValue(i));
							}
						}
						element.put("", reader.getLocalName());
						found.add(element);
					}
				}
				return found;
			}
			// Los bytes ya están en memoria: cualquier falla al leerlos es del archivo, también una codificación que
			// no existe.
			catch (XMLStreamException | RuntimeException unreadable) {
				return null;
			}
		}

		/** Descomprime la parte entera a {@code out} y devuelve su comienzo. */
		byte[] drain(ZipFile zip, ZipEntry entry, OutputStream out) throws IOException {
			byte[] block = new byte[64 * 1024];
			byte[] head = new byte[512];
			int kept = 0;
			try (InputStream in = zip.getInputStream(entry)) {
				for (int read = in.read(block); read >= 0; read = in.read(block)) {
					spend(read);
					int more = Math.min(read, head.length - kept);
					System.arraycopy(block, 0, head, kept, more);
					kept += more;
					out.write(block, 0, read);
				}
			}
			return Arrays.copyOf(head, kept);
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
