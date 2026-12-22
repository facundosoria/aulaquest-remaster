package com.aulaquest.grader.archive;

import static java.nio.charset.StandardCharsets.ISO_8859_1;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Lee a memoria un tar de GitHub sin comprimir, por lo permitido: formato POSIX ({@code ustar}), archivos, carpetas
 * y los dos encabezados PAX que escribe {@code git archive}. Cualquier otra cosa (enlaces, dispositivos, archivos
 * dispersos, extensiones de GNU, gzip) rechaza el archivo entero. Todo cuelga de una sola carpeta, la que agrega
 * GitHub, que se quita ({@code stripComponents: 1} del plan de corrida).
 *
 * <p>Los topes son los del sistema viejo
 * ({@code services/sandbox/grader-agent/src/main/java/ar/edu/utn/frc/tup/p4/agent/run/SourceArchive.java:36-44}) y
 * se cuentan mientras se lee. Como no hay descompresión, no hay bomba de compresión.
 *
 * <p>El JDK no lee tar. Se escribe este lector en vez de sumar una biblioteca porque lo que se acepta es muy poco, y
 * una biblioteca general entiende (y aplica sola) justo lo que acá hay que rechazar.
 */
final class TarReader {

	static final int MAX_ENTRIES = 5000;
	static final int MAX_FILE_BYTES = 10 * 1024 * 1024;
	static final long MAX_TOTAL_BYTES = 50L * 1024 * 1024;
	/** Niveles y bytes de una ruta, sin la carpeta de GitHub: los mismos que acepta el editor de {@code practical}. */
	static final int MAX_DEPTH = 32;
	static final int MAX_PATH_BYTES = 256;
	static final int MAX_PAX_BYTES = 4096;

	private static final int BLOCK = 512;
	private static final Pattern SEGMENT = Pattern.compile("[A-Za-z0-9._-]{1,255}");
	/** Los nombres que Windows reserva para dispositivos, con o sin extensión. */
	private static final Pattern DEVICE = Pattern.compile("(?i)(CON|PRN|AUX|NUL|COM[0-9]|LPT[0-9])(\\..*)?");
	private static final Set<String> GLOBAL_KEYS = Set.of("comment");
	private static final Set<String> ENTRY_KEYS =
			Set.of("path", "comment", "mtime", "atime", "ctime", "uid", "gid", "uname", "gname");

	private final InputStream in;
	private final String side;
	private final Map<String, byte[]> files = new LinkedHashMap<>();
	private final PathTree tree = new PathTree();
	private String wrapper;
	private int entries;
	private long total;

	private TarReader(InputStream in, String side) {
		this.in = in;
		this.side = side;
	}

	/**
	 * @param side {@code SOURCE} o {@code TESTS}: va adelante del motivo
	 * @return los archivos, por su ruta relativa con {@code /}
	 */
	static Map<String, byte[]> read(InputStream in, String side) throws ArchiveRejected, IOException {
		TarReader reader = new TarReader(in, side);
		reader.readAll();
		return reader.files;
	}

	private void readAll() throws ArchiveRejected, IOException {
		String longPath = null;
		boolean extended = false;
		for (boolean first = true;; first = false) {
			byte[] header = exactly(BLOCK);
			if (isZero(header)) {
				// El final son dos bloques de ceros: POSIX lo pide y git archive, que arma los tar de GitHub, siempre
				// los escribe. Con uno solo, un archivo cortado justo ahí pasaría por entero.
				if (extended || !isZero(exactly(BLOCK))) {
					throw reject("UNREADABLE");
				}
				return;
			}
			check(header);
			long size = octal(header, 124, 12);
			char type = (char) header[156];
			if (type == 'x' || type == 'g') {
				if (extended || (type == 'g' && !first) || size > MAX_PAX_BYTES) {
					throw reject("UNREADABLE");
				}
				Map<String, String> records = pax(data((int) size), type == 'g' ? GLOBAL_KEYS : ENTRY_KEYS);
				longPath = records.get("path");
				extended = type == 'x';
				continue;
			}
			if (type != '0' && type != '\0' && type != '5') {
				throw reject("ENTRY_TYPE");
			}
			String name = longPath != null ? longPath : ustarName(header);
			longPath = null;
			extended = false;
			store(name, type == '5', size);
		}
	}

	private void store(String name, boolean directory, long size) throws ArchiveRejected, IOException {
		if (++entries > MAX_ENTRIES) {
			throw reject("TOO_MANY_ENTRIES");
		}
		if (directory && size != 0) {
			throw reject("UNREADABLE");
		}
		if (size > MAX_FILE_BYTES) {
			throw reject("FILE_TOO_LARGE");
		}
		if (total + size > MAX_TOTAL_BYTES) {
			throw reject("TOTAL_TOO_LARGE");
		}
		List<String> segments = segments(directory && name.endsWith("/") ? name.substring(0, name.length() - 1) : name);
		byte[] content = data((int) size);
		total += content.length;
		if (wrapper == null) {
			wrapper = segments.getFirst();
		}
		if (!wrapper.equals(segments.getFirst()) || (segments.size() == 1 && !directory)) {
			throw reject("LAYOUT");
		}
		List<String> relative = segments.subList(1, segments.size());
		if (relative.isEmpty()) {
			return;
		}
		if (relative.size() > MAX_DEPTH) {
			throw reject("TOO_DEEP");
		}
		String path = String.join("/", relative);
		if (path.length() > MAX_PATH_BYTES) {
			throw reject("PATH_TOO_LONG");
		}
		if (!tree.add(relative, !directory)) {
			throw reject("NAME_COLLISION");
		}
		if (!directory) {
			files.put(path, content);
		}
	}

	/**
	 * Cada parte de la ruta, por lo permitido. Sin barra invertida ni {@code :} no hay rutas de Windows ni unidades;
	 * una parte vacía es una ruta absoluta o una barra doble; el punto al final cubre {@code .} y {@code ..}, además
	 * de los nombres que Windows recorta. Un {@code -} adelante haría que una herramienta tome el nombre por una opción.
	 */
	private List<String> segments(String name) throws ArchiveRejected {
		List<String> segments = List.of(name.split("/", -1));
		for (String segment : segments) {
			if (!SEGMENT.matcher(segment).matches() || segment.endsWith(".") || segment.startsWith("-")
					|| DEVICE.matcher(segment).matches()) {
				throw reject("ENTRY_NAME");
			}
		}
		return segments;
	}

	private void check(byte[] header) throws ArchiveRejected {
		long sum = 0;
		for (int i = 0; i < BLOCK; i++) {
			sum += i >= 148 && i < 156 ? ' ' : header[i] & 0xff;
		}
		if (!"ustar\0".equals(new String(header, 257, 6, ISO_8859_1)) || sum != octal(header, 148, 8)) {
			throw reject("UNREADABLE");
		}
	}

	private long octal(byte[] header, int offset, int length) throws ArchiveRejected {
		String text = new String(header, offset, length, ISO_8859_1).replace('\0', ' ').strip();
		if (!text.matches("[0-7]{1,12}")) {
			throw reject("UNREADABLE");
		}
		return Long.parseLong(text, 8);
	}

	private static String ustarName(byte[] header) {
		String name = text(header, 0, 100);
		String prefix = text(header, 345, 155);
		return prefix.isEmpty() ? name : prefix + "/" + name;
	}

	private static String text(byte[] header, int offset, int length) {
		int end = offset;
		while (end < offset + length && header[end] != 0) {
			end++;
		}
		return new String(header, offset, end - offset, ISO_8859_1);
	}

	/** Registros {@code "largo clave=valor\n"}, donde el largo cuenta el registro entero. */
	private Map<String, String> pax(byte[] body, Set<String> allowed) throws ArchiveRejected {
		String text = new String(body, ISO_8859_1);
		Map<String, String> records = new LinkedHashMap<>();
		for (int start = 0; start < text.length();) {
			int space = text.indexOf(' ', start);
			if (space < 0 || !text.substring(start, space).matches("[1-9][0-9]{0,3}")) {
				throw reject("UNREADABLE");
			}
			int end = start + Integer.parseInt(text.substring(start, space));
			int equals = text.indexOf('=', space);
			if (end > text.length() || equals < 0 || equals >= end - 1 || text.charAt(end - 1) != '\n') {
				throw reject("UNREADABLE");
			}
			String key = text.substring(space + 1, equals);
			if (!allowed.contains(key) || records.put(key, text.substring(equals + 1, end - 1)) != null) {
				throw reject("ENTRY_TYPE");
			}
			start = end;
		}
		return records;
	}

	/** El contenido de una entrada y su relleno hasta el bloque. */
	private byte[] data(int size) throws ArchiveRejected, IOException {
		byte[] content = exactly(size);
		exactly((BLOCK - size % BLOCK) % BLOCK);
		return content;
	}

	/** Un archivo que termina antes (cortado, o sin su bloque final de ceros) no se acepta. */
	private byte[] exactly(int length) throws ArchiveRejected, IOException {
		byte[] bytes = in.readNBytes(length);
		if (bytes.length != length) {
			throw reject("UNREADABLE");
		}
		return bytes;
	}

	private static boolean isZero(byte[] block) {
		return Arrays.equals(block, new byte[BLOCK]);
	}

	private ArchiveRejected reject(String reason) {
		return new ArchiveRejected(side + "_" + reason);
	}
}
