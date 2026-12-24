package com.aulaquest.courses.domain.rules;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

import com.aulaquest.courses.domain.Enrollment;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * El archivo del padrón: de los bytes a las filas que entran y los errores de las demás
 * ({@code docs/specs/courses-padron-e-invitaciones/spec.md}, "El archivo").
 *
 * <ul>
 *   <li>Lo que impide saber qué dice el archivo lo rechaza entero con {@link ProblemException}: el tamaño, UTF-16, el
 *       encabezado, las comillas mal puestas, ninguna fila o más de {@value #MAX_ROWS}.</li>
 *   <li>Lo que está mal en una fila es un error de esa fila, sin copiar el contenido de la celda.</li>
 *   <li>Qué correo, nombre y apellido sirven para una cuenta no se decide acá: lo dice la comprobación que se le
 *       pasa.</li>
 * </ul>
 */
public final class RosterCsv {

	public static final int MAX_BYTES = 256 * 1024;
	/** Filas con algo escrito, sin contar el encabezado. */
	public static final int MAX_ROWS = 1000;

	public static final String EMAIL = "email";
	public static final String FIRST_NAMES = "first_names";
	public static final String LAST_NAMES = "last_names";
	public static final String STUDENT_NUMBER = "student_number";
	/** El campo de un error que es de la fila entera. */
	public static final String ROW = "row";

	public static final String COLUMN_COUNT = "COLUMN_COUNT";
	public static final String FORMULA = "FORMULA";
	public static final String INVALID_CHARACTER = "INVALID_CHARACTER";
	public static final String REQUIRED = "REQUIRED";
	public static final String TOO_LONG = "TOO_LONG";
	public static final String DUPLICATE = "DUPLICATE";

	private static final List<String> COLUMNS = List.of(EMAIL, FIRST_NAMES, LAST_NAMES, STUDENT_NUMBER);

	/**
	 * Una fila que entra, con los valores ya normalizados.
	 *
	 * @param number el número de fila de la planilla: el encabezado es la 1
	 * @param studentNumber {@code null} si no vino
	 */
	public record Row(int number, String email, String firstNames, String lastNames, String studentNumber) {

		/** Sin los datos de la persona: una fila que termine en un log o en un error dice solo cuál es. */
		@Override
		public String toString() {
			return "Row[number=" + number + "]";
		}
	}

	/** Lo que la comprobación de la cuenta encontró mal en una fila. */
	public record Problem(String field, String code) {
	}

	public record RowError(int row, String field, String code) {
	}

	/**
	 * @param rows filas con algo escrito
	 * @param duplicated filas repetidas de otra anterior del archivo
	 * @param rejected filas con cualquier otro error
	 */
	public record Result(int rows, List<Row> accepted, int duplicated, int rejected, List<RowError> errors) {
	}

	private RosterCsv() {
	}

	/**
	 * @param file el cuerpo tal como llegó
	 * @param accountCheck qué impide crear la cuenta de una fila; se llama solo con las que pasaron lo del archivo, y
	 *     antes de ver si está repetida: la que no sirve no le saca el lugar a una posterior que sí
	 */
	public static Result read(byte[] file, Function<Row, List<Problem>> accountCheck) {
		if (file.length > MAX_BYTES) {
			throw new ProblemException(ProblemType.PAYLOAD_TOO_LARGE, "El archivo pasa de 256 KB.");
		}
		String text = decode(file);
		Reader reader = new Reader(text, separator(text));
		List<String> header = header(reader.next());

		int rows = 0;
		int duplicated = 0;
		int rejected = 0;
		List<Row> accepted = new ArrayList<>();
		List<RowError> errors = new ArrayList<>();
		Set<String> emails = new HashSet<>();
		Set<String> studentNumbers = new HashSet<>();
		int number = 1;
		for (Line record = reader.next(); record != null; record = reader.next()) {
			number++;
			if (record.blank()) {
				continue;
			}
			if (++rows > MAX_ROWS) {
				throw invalid("El archivo pasa de " + MAX_ROWS + " filas.");
			}
			if (record.size() != header.size()) {
				errors.add(new RowError(number, ROW, COLUMN_COUNT));
				rejected++;
				continue;
			}
			int before = errors.size();
			Row row = row(number, header, record.cells(), errors);
			if (errors.size() == before) {
				for (Problem problem : accountCheck.apply(row)) {
					errors.add(new RowError(number, problem.field(), problem.code()));
				}
			}
			if (errors.size() > before) {
				rejected++;
			}
			else if (emails.contains(row.email())) {
				errors.add(new RowError(number, EMAIL, DUPLICATE));
				duplicated++;
			}
			else if (row.studentNumber() != null && studentNumbers.contains(row.studentNumber())) {
				errors.add(new RowError(number, STUDENT_NUMBER, DUPLICATE));
				duplicated++;
			}
			else {
				emails.add(row.email());
				if (row.studentNumber() != null) {
					studentNumbers.add(row.studentNumber());
				}
				accepted.add(row);
			}
		}
		if (rows == 0) {
			throw invalid("El archivo no tiene ninguna fila.");
		}
		return new Result(rows, List.copyOf(accepted), duplicated, rejected, List.copyOf(errors));
	}

	/**
	 * Una fila cargada a mano, con las mismas reglas que las del archivo. Lo que falta vale como una celda vacía.
	 *
	 * @return una sola fila: la que entra en {@code accepted}, o sus errores (con el número de fila 1)
	 */
	public static Result one(String email, String firstNames, String lastNames, String studentNumber,
			Function<Row, List<Problem>> accountCheck) {
		List<RowError> errors = new ArrayList<>();
		List<String> cells = Stream.of(email, firstNames, lastNames, studentNumber)
				.map(value -> value == null ? "" : value)
				.toList();
		Row row = row(1, COLUMNS, cells, errors);
		if (errors.isEmpty()) {
			for (Problem problem : accountCheck.apply(row)) {
				errors.add(new RowError(1, problem.field(), problem.code()));
			}
		}
		return new Result(1, errors.isEmpty() ? List.of(row) : List.of(), 0, errors.isEmpty() ? 0 : 1,
				List.copyOf(errors));
	}

	/** UTF-8, con o sin marca inicial; si no es válido, Windows-1252, que es como guarda Excel. */
	private static String decode(byte[] file) {
		if (startsWith(file, 0xFF, 0xFE) || startsWith(file, 0xFE, 0xFF)) {
			throw invalid("El archivo está en UTF-16: hay que guardarlo como CSV en UTF-8.");
		}
		int skip = startsWith(file, 0xEF, 0xBB, 0xBF) ? 3 : 0;
		try {
			// Un decodificador nuevo rechaza lo mal formado en vez de reemplazarlo.
			return StandardCharsets.UTF_8.newDecoder()
					.decode(ByteBuffer.wrap(file, skip, file.length - skip))
					.toString();
		}
		catch (CharacterCodingException notUtf8) {
			return new String(file, skip, file.length - skip, Charset.forName("windows-1252"));
		}
	}

	private static boolean startsWith(byte[] file, int... prefix) {
		if (file.length < prefix.length) {
			return false;
		}
		for (int i = 0; i < prefix.length; i++) {
			if ((file[i] & 0xFF) != prefix[i]) {
				return false;
			}
		}
		return true;
	}

	/** La primera coma o punto y coma del encabezado, fuera de comillas. */
	private static char separator(String text) {
		boolean quoted = false;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c == '"') {
				quoted = !quoted;
			}
			else if (!quoted && (c == ',' || c == ';')) {
				return c;
			}
			else if (!quoted && (c == '\r' || c == '\n')) {
				break;
			}
		}
		return ',';
	}

	private static List<String> header(Line record) {
		if (record == null || record.blank()) {
			throw invalid("El archivo está vacío o no empieza con el encabezado.");
		}
		List<String> names = record.cells().stream().map(String::strip).toList();
		if (record.size() != names.size() || !COLUMNS.containsAll(names) || new HashSet<>(names).size() != names.size()
				|| !names.containsAll(List.of(EMAIL, FIRST_NAMES, LAST_NAMES))) {
			throw invalid("El encabezado lleva " + EMAIL + ", " + FIRST_NAMES + " y " + LAST_NAMES + ", y si se quiere "
					+ STUDENT_NUMBER + ", sin repetir ni agregar columnas.");
		}
		return names;
	}

	/** La fila normalizada. Lo que tenga mal queda en {@code errors}, y entonces la fila no sirve. */
	private static Row row(int number, List<String> header, List<String> cells, List<RowError> errors) {
		String[] values = new String[COLUMNS.size()];
		for (int i = 0; i < COLUMNS.size(); i++) {
			String column = COLUMNS.get(i);
			int at = header.indexOf(column);
			if (at < 0) {
				continue;
			}
			String raw = cells.get(at);
			String code = null;
			if (startsLikeFormula(raw)) {
				code = FORMULA;
			}
			else if (raw.chars().anyMatch(RosterCsv::isForbidden)) {
				code = INVALID_CHARACTER;
			}
			else {
				values[i] = normalize(column, raw);
				if (column.equals(STUDENT_NUMBER)) {
					if (values[i].length() > Enrollment.MAX_STUDENT_NUMBER) {
						code = TOO_LONG;
					}
					else if (values[i].isEmpty()) {
						values[i] = null;
					}
				}
				else if (values[i].isEmpty()) {
					code = REQUIRED;
				}
			}
			if (code != null) {
				errors.add(new RowError(number, column, code));
			}
		}
		return new Row(number, values[0], values[1], values[2], values[3]);
	}

	/** Se mira la celda como llegó y sin los espacios de adelante: una planilla lee las dos como fórmula. */
	private static boolean startsLikeFormula(String raw) {
		if (raw.startsWith("\t") || raw.startsWith("\r")) {
			return true;
		}
		String stripped = raw.strip();
		return !stripped.isEmpty() && "=+-@".indexOf(stripped.charAt(0)) >= 0;
	}

	/**
	 * Controles (el nulo y los saltos de línea entre ellos), separadores de línea de Unicode y el carácter de
	 * reemplazo, que es lo que queda de un byte que Windows-1252 no define.
	 */
	private static boolean isForbidden(int c) {
		return Character.isISOControl(c) || c == 0x2028 || c == 0x2029 || c == 0xFFFD;
	}

	/** Como se guarda y como se mide. El correo, como el de una cuenta; el nombre, como al corregirlo. */
	private static String normalize(String column, String raw) {
		if (column.equals(EMAIL)) {
			return raw.strip().toLowerCase(Locale.ROOT);
		}
		if (column.equals(STUDENT_NUMBER)) {
			return raw.strip();
		}
		String composed = Normalizer.normalize(raw, Normalizer.Form.NFC).strip();
		StringBuilder name = new StringBuilder(composed.length());
		for (int i = 0; i < composed.length(); i++) {
			char c = composed.charAt(i);
			if (c != ' ' || composed.charAt(i - 1) != ' ') {
				name.append(c);
			}
		}
		return name.toString();
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}

	/**
	 * Un renglón de la planilla, que puede ocupar varios del archivo.
	 *
	 * @param cells las primeras celdas: una más que las columnas posibles alcanza para saber que sobran
	 * @param size cuántas tenía
	 * @param blank ninguna tiene más que espacios
	 */
	private record Line(List<String> cells, int size, boolean blank) {
	}

	/** Lector de estados de CSV, estricto con las comillas. */
	private static final class Reader {

		private final String text;
		private final char separator;
		private int position;

		Reader(String text, char separator) {
			this.text = text;
			this.separator = separator;
		}

		/** @return el renglón que sigue, o {@code null} si no hay más */
		Line next() {
			if (position >= text.length()) {
				return null;
			}
			List<String> cells = new ArrayList<>();
			int size = 0;
			boolean blank = true;
			while (true) {
				String cell = position < text.length() && text.charAt(position) == '"' ? quoted() : plain();
				size++;
				if (cells.size() <= COLUMNS.size()) {
					cells.add(cell);
				}
				blank = blank && cell.chars().allMatch(c -> c == ' ');
				if (position >= text.length() || text.charAt(position) != separator) {
					break;
				}
				position++;
			}
			if (position < text.length()) {
				position += text.startsWith("\r\n", position) ? 2 : 1;
			}
			return new Line(cells, size, blank);
		}

		private boolean atCellEnd() {
			if (position >= text.length()) {
				return true;
			}
			char c = text.charAt(position);
			return c == separator || c == '\r' || c == '\n';
		}

		private String plain() {
			int start = position;
			while (!atCellEnd()) {
				if (text.charAt(position) == '"') {
					throw invalid("Hay una comilla en medio de una celda sin comillas.");
				}
				position++;
			}
			return text.substring(start, position);
		}

		private String quoted() {
			StringBuilder cell = new StringBuilder();
			position++;
			while (position < text.length()) {
				char c = text.charAt(position++);
				if (c != '"') {
					cell.append(c);
				}
				else if (position < text.length() && text.charAt(position) == '"') {
					cell.append('"');
					position++;
				}
				else if (atCellEnd()) {
					return cell.toString();
				}
				else {
					throw invalid("Hay texto después de la comilla que cierra una celda.");
				}
			}
			throw invalid("Hay una comilla sin cerrar.");
		}
	}
}
