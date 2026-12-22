package com.aulaquest.ai.domain.rules;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Saca de un texto libre el nombre, el apellido, el correo y el legajo de quien escribe, y cualquier correo, UUID
 * o número de 8 a 12 dígitos, y pone una marca fija en su lugar. Es una capa de más (spec de {@code ai}, "Qué
 * sale hacia el proveedor"): no es la garantía, que es que el pedido no tiene dónde poner un dato de una persona,
 * y hay formas de escribir un dato que no reconoce (con palabras, con letras de otro alfabeto, partido entre dos
 * mensajes).
 *
 * <p>Se busca sobre una copia "plegada" del texto, en la que cada carácter recuerda de qué parte del original
 * salió: sin mayúsculas, sin tildes ni otras marcas (compuestas o sueltas), sin caracteres invisibles, con las
 * formas de compatibilidad (ancho completo, ligaduras, letras matemáticas) llevadas a la común, y con todos los
 * espacios como {@code ' '} y los guiones como {@code '-'}. Lo que no coincide queda como estaba.
 *
 * <ul>
 * <li>Un nombre o apellido se busca entero y por cada palabra. Los de cinco letras o más se reemplazan también
 * pegados a otra cosa; los más cortos, solo si no están dentro de otra palabra. Se reconocen deletreados
 * ({@code A l v a r e z}) y, los largos, cortados ({@code Alva-rez}). Las partículas ({@code de}, {@code la}…) no
 * se buscan sueltas cuando el nombre tiene más palabras, ni las letras sueltas.</li>
 * <li>El legajo, desde tres caracteres, con hasta dos separadores entre ellos.</li>
 * <li>Un número: de 8 a 12 dígitos seguidos, o escritos en grupos separados por espacio, punto o guion en los que
 * cada grupo después del primero tiene tres dígitos o más ({@code 12.345.678}; una fecha {@code 2026-12-21} no
 * entra), más el dígito verificador de un CUIL.</li>
 * </ul>
 */
public final class Redactor {

	public static final String FIRST_NAME = "[nombre]";
	public static final String LAST_NAME = "[apellido]";
	public static final String EMAIL = "[correo]";
	public static final String STUDENT_NUMBER = "[legajo]";
	public static final String ID = "[identificador]";
	public static final String NUMBER = "[número]";

	/** De mayor a menor: si dos coincidencias se pisan, queda la marca de la primera de esta lista. */
	private static final List<String> PRIORITY = List.of(EMAIL, ID, STUDENT_NUMBER, FIRST_NAME, LAST_NAME, NUMBER);

	private static final Set<String> PARTICLES =
			Set.of("de", "del", "la", "las", "los", "da", "das", "do", "dos", "di", "van", "von", "der", "den", "y", "e",
					"san", "santa", "mac");

	private static final Set<Character.UnicodeScript> UNSPACED = Set.of(Character.UnicodeScript.HAN,
			Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA, Character.UnicodeScript.HANGUL,
			Character.UnicodeScript.THAI, Character.UnicodeScript.LAO, Character.UnicodeScript.KHMER,
			Character.UnicodeScript.MYANMAR);

	private static final String LOCAL_PART_SIGNS = ".!#$%&'*+-/=?^_`{|}~";

	private final List<Term> terms;

	public Redactor(PersonData person) {
		this.terms = termsOf(Objects.requireNonNull(person, "Falta quién escribe"));
	}

	public String redact(String text) {
		Objects.requireNonNull(text, "Falta el texto");
		Folded folded = Folded.of(text);
		List<Match> matches = new ArrayList<>();
		findEmails(folded, matches);
		findIds(folded, matches);
		findNumbers(folded, matches);
		terms.forEach(term -> findTerm(folded, term, matches));
		return replace(text, folded, matches);
	}

	/** Reemplaza las coincidencias, juntando las que se pisan en el original. */
	private static String replace(String text, Folded folded, List<Match> matches) {
		if (matches.isEmpty()) {
			return text;
		}
		List<Match> original = matches.stream()
				.map(match -> new Match(folded.start[match.from], folded.end[match.to - 1], match.mark))
				.sorted(Comparator.comparingInt(Match::from))
				.toList();
		StringBuilder out = new StringBuilder();
		int copied = 0;
		int from = original.getFirst().from;
		int to = original.getFirst().to;
		String mark = original.getFirst().mark;
		for (Match match : original) {
			if (match.from >= to) {
				out.append(text, copied, from).append(mark);
				copied = to;
				from = match.from;
				to = match.to;
				mark = match.mark;
			} else {
				to = Math.max(to, match.to);
				if (PRIORITY.indexOf(match.mark) < PRIORITY.indexOf(mark)) {
					mark = match.mark;
				}
			}
		}
		out.append(text, copied, from).append(mark);
		return out.append(text, to, text.length()).toString();
	}

	private static void findEmails(Folded text, List<Match> matches) {
		int[] c = text.chars;
		for (int at = 0; at < text.size; at++) {
			if (c[at] != '@') {
				continue;
			}
			int left = at;
			while (left > 0 && at - left < 2 && c[left - 1] == ' ') {
				left--;
			}
			boolean spaced = left < at;
			int localEnd = left;
			while (left > 0 && isLocalPart(c[left - 1])) {
				left--;
			}
			int right = at + 1;
			while (right < text.size && right - at <= 2 && c[right] == ' ') {
				right++;
			}
			spaced |= right > at + 1;
			int domain = right;
			while (right < text.size && (Character.isLetterOrDigit(c[right]) || c[right] == '.' || c[right] == '-'
					|| c[right] == '_')) {
				right++;
			}
			while (right > domain && (c[right - 1] == '.' || c[right - 1] == '-')) {
				right--;
			}
			if (left == localEnd || right == domain || !Character.isLetterOrDigit(c[domain])) {
				continue;
			}
			// "a @ b" con espacios es código o prosa: ahí se pide un dominio con punto.
			if (spaced && !hasDotAndLetter(c, domain, right)) {
				continue;
			}
			matches.add(new Match(left, right, EMAIL));
		}
	}

	private static boolean isLocalPart(int c) {
		return Character.isLetterOrDigit(c) || LOCAL_PART_SIGNS.indexOf(c) >= 0;
	}

	private static boolean hasDotAndLetter(int[] c, int from, int to) {
		for (int i = from + 1; i < to - 1; i++) {
			if (c[i] == '.' && Character.isLetter(c[i + 1])) {
				return true;
			}
		}
		return false;
	}

	/** UUID con guiones (8-4-4-4-12), o sus 32 dígitos hexadecimales seguidos. */
	private static void findIds(Folded text, List<Match> matches) {
		int run = 0;
		for (int i = 0; i <= text.size; i++) {
			if (i < text.size && isHex(text.chars[i])) {
				run++;
				continue;
			}
			if (run == 32) {
				matches.add(new Match(i - run, i, ID));
			}
			run = 0;
		}
		for (int i = 0; i + 36 <= text.size; i++) {
			if (isDashedId(text.chars, i)) {
				matches.add(new Match(i, i + 36, ID));
			}
		}
	}

	private static boolean isDashedId(int[] c, int from) {
		for (int i = 0; i < 36; i++) {
			boolean dash = i == 8 || i == 13 || i == 18 || i == 23;
			if (dash ? c[from + i] != '-' : !isHex(c[from + i])) {
				return false;
			}
		}
		return true;
	}

	private static boolean isHex(int c) {
		return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f');
	}

	private static void findNumbers(Folded text, List<Match> matches) {
		List<int[]> runs = new ArrayList<>();
		for (int i = 0; i < text.size; i++) {
			if (isDigit(text.chars[i])) {
				int from = i;
				while (i + 1 < text.size && isDigit(text.chars[i + 1])) {
					i++;
				}
				runs.add(new int[] { from, i + 1 });
			}
		}
		for (int first = 0; first < runs.size(); first++) {
			int digits = 0;
			int to = -1;
			for (int next = first; next < runs.size(); next++) {
				int[] run = runs.get(next);
				int length = run[1] - run[0];
				if (next > first && !continues(text.chars, runs.get(next - 1), run)) {
					break;
				}
				digits += length;
				if (digits > 12) {
					break;
				}
				if (digits >= 8) {
					to = run[1];
				}
			}
			if (to >= 0) {
				matches.add(new Match(runs.get(first)[0], to, NUMBER));
			}
		}
	}

	/** Si {@code run} es parte del mismo número que el grupo anterior. */
	private static boolean continues(int[] c, int[] previous, int[] run) {
		int from = previous[1];
		int to = run[0];
		// El dígito verificador de un CUIL: 20-12345678-9.
		if (run[1] - run[0] == 1) {
			return previous[1] - previous[0] >= 7 && to - from == 1 && c[from] == '-';
		}
		if (run[1] - run[0] < 3 || to - from > 3) {
			return false;
		}
		for (int i = from; i < to; i++) {
			if (c[i] != ' ' && c[i] != '.' && c[i] != '-') {
				return false;
			}
		}
		return true;
	}

	private static boolean isDigit(int c) {
		return c >= '0' && c <= '9';
	}

	private static void findTerm(Folded text, Term term, List<Match> matches) {
		for (int from = 0; from < text.size; from++) {
			if (text.chars[from] != term.chars[0]) {
				continue;
			}
			int to = term.match(text, from, false);
			if (to < 0 && term.canBeSpelled()) {
				to = term.match(text, from, true);
			}
			if (to >= 0) {
				matches.add(new Match(from, to, term.mark));
			}
		}
	}

	private static List<Term> termsOf(PersonData person) {
		List<Term> terms = new ArrayList<>();
		List<int[]> first = words(person.firstNames());
		List<int[]> last = words(person.lastNames());
		addName(terms, first, FIRST_NAME);
		addName(terms, last, LAST_NAME);
		// Enteros y de a pares, en los dos órdenes: "juanperez" y "perezjuan" pegados.
		if (!first.isEmpty() && !last.isEmpty()) {
			addPhrase(terms, concat(first, last), FIRST_NAME);
			addPhrase(terms, concat(last, first), LAST_NAME);
			for (int[] given : first) {
				for (int[] family : last) {
					if (isSearchable(given, first) && isSearchable(family, last)) {
						addPhrase(terms, List.of(given, family), FIRST_NAME);
						addPhrase(terms, List.of(family, given), LAST_NAME);
					}
				}
			}
		}
		List<int[]> email = words(person.email());
		if (!email.isEmpty()) {
			addPhrase(terms, email, EMAIL);
		}
		addStudentNumber(terms, words(person.studentNumber()));
		return terms;
	}

	private static void addName(List<Term> terms, List<int[]> words, String mark) {
		if (words.size() > 1) {
			addPhrase(terms, words, mark);
		}
		words.stream().filter(word -> isSearchable(word, words))
				.forEach(word -> addPhrase(terms, List.of(word), mark));
	}

	private static boolean isSearchable(int[] word, List<int[]> field) {
		if (isUnspaced(word)) {
			return true;
		}
		return word.length > 1 && (field.size() == 1 || !PARTICLES.contains(new String(word, 0, word.length)));
	}

	private static void addPhrase(List<Term> terms, List<int[]> words, String mark) {
		int[] chars = words.stream().flatMapToInt(Arrays::stream).toArray();
		if (chars.length < 2 && !isUnspaced(chars)) {
			return;
		}
		boolean[] wordStart = new boolean[chars.length];
		int at = 0;
		for (int[] word : words) {
			wordStart[at] = true;
			at += word.length;
		}
		boolean unspaced = isUnspaced(chars);
		boolean longEnough = chars.length >= 5;
		terms.add(new Term(chars, wordStart, mark, longEnough ? 3 : 0, !longEnough && !unspaced, false));
	}

	private static void addStudentNumber(List<Term> terms, List<int[]> words) {
		int[] chars = words.stream().flatMapToInt(Arrays::stream).toArray();
		addDigits(terms, chars);
		// "L-12345": también el número sin el prefijo.
		int from = 0;
		for (int i = 0; i <= chars.length; i++) {
			if (i == chars.length || !isDigit(chars[i])) {
				if (i - from >= 4 && i - from < chars.length) {
					addDigits(terms, Arrays.copyOfRange(chars, from, i));
				}
				from = i + 1;
			}
		}
	}

	private static void addDigits(List<Term> terms, int[] chars) {
		if (chars.length >= 3) {
			boolean[] wordStart = new boolean[chars.length];
			terms.add(new Term(chars, wordStart, STUDENT_NUMBER, 2, true, true));
		}
	}

	private static List<int[]> concat(List<int[]> first, List<int[]> second) {
		List<int[]> all = new ArrayList<>(first);
		all.addAll(second);
		return all;
	}

	/** Las palabras de un dato, plegadas igual que el texto. */
	private static List<int[]> words(String value) {
		List<int[]> words = new ArrayList<>();
		if (value == null) {
			return words;
		}
		Folded folded = Folded.of(value);
		int from = 0;
		for (int i = 0; i <= folded.size; i++) {
			if (i == folded.size || !Character.isLetterOrDigit(folded.chars[i])) {
				if (i > from) {
					words.add(Arrays.copyOfRange(folded.chars, from, i));
				}
				from = i + 1;
			}
		}
		return words;
	}

	/** Escrituras que no separan las palabras con espacios: no se les puede pedir un borde de palabra. */
	private static boolean isUnspaced(int[] chars) {
		return Arrays.stream(chars).anyMatch(c -> UNSPACED.contains(Character.UnicodeScript.of(c)));
	}

	private record Match(int from, int to, String mark) {
	}

	/**
	 * @param wordStart dónde empieza cada palabra: entre palabras se admiten hasta tres separadores
	 * @param innerGap cuántos separadores se admiten dentro de una palabra
	 * @param bounded si siempre se pide que no esté dentro de algo más largo
	 * @param digits el borde es "no hay otro dígito" en vez de "no hay otra letra"
	 */
	private record Term(int[] chars, boolean[] wordStart, String mark, int innerGap, boolean bounded, boolean digits) {

		boolean canBeSpelled() {
			return !digits && innerGap == 0 && chars.length >= 3;
		}

		/** Hasta dónde llega la coincidencia que empieza en {@code from}, o -1. */
		int match(Folded text, int from, boolean spelled) {
			int at = from;
			boolean split = false;
			for (int i = 1; i < chars.length; i++) {
				at++;
				int gap = 0;
				while (at < text.size && gap < 3 && !Character.isLetterOrDigit(text.chars[at])) {
					at++;
					gap++;
				}
				if (at >= text.size || text.chars[at] != chars[i]) {
					return -1;
				}
				if (!wordStart[i]) {
					if (spelled ? gap != 1 : gap > innerGap) {
						return -1;
					}
					split |= gap > 0;
				}
			}
			boolean needsBorders = bounded || split;
			if (needsBorders && !(border(text, from) && border(text, at + 1))) {
				return -1;
			}
			return at + 1;
		}

		/** Si entre la posición anterior y {@code at} se puede cortar. */
		private boolean border(Folded text, int at) {
			if (at <= 0 || at >= text.size) {
				return true;
			}
			if (digits) {
				return !(isDigit(text.chars[at - 1]) && isDigit(text.chars[at]));
			}
			return !Character.isLetter(text.chars[at - 1]) || !Character.isLetter(text.chars[at]) || text.camel[at];
		}
	}

	/** El texto plegado: por cada carácter, de qué índices del original salió, y si ahí empieza una mayúscula. */
	private static final class Folded {

		private int[] chars;
		private int[] start;
		private int[] end;
		/** {@code JuanPerez}: una mayúscula después de una minúscula es un borde de palabra. */
		private boolean[] camel;
		private int size;

		static Folded of(String text) {
			Folded folded = new Folded();
			folded.grow(text.length() + 16);
			boolean lowerBefore = false;
			int length;
			for (int at = 0; at < text.length(); at += length) {
				int original = text.codePointAt(at);
				length = Character.charCount(original);
				if (isIgnored(original)) {
					folded.extend(at + length);
					continue;
				}
				boolean startsCamel = lowerBefore && Character.isUpperCase(original);
				lowerBefore = Character.isLowerCase(original);
				String decomposed = Normalizer.normalize(Character.toString(original), Normalizer.Form.NFKD);
				for (int code : decomposed.codePoints().toArray()) {
					if (isIgnored(code)) {
						folded.extend(at + length);
						continue;
					}
					if (code == 'ß' || code == 'ẞ') {
						folded.add('s', at, at + length, startsCamel);
						folded.add('s', at, at + length, false);
					} else {
						folded.add(fold(code), at, at + length, startsCamel);
					}
					startsCamel = false;
				}
			}
			return folded;
		}

		/** Marcas, caracteres de formato e invisibles: no cortan una palabra. */
		private static boolean isIgnored(int code) {
			return switch (Character.getType(code)) {
				case Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK,
						Character.FORMAT -> true;
				case Character.CONTROL -> code != '\n' && code != '\r' && code != '\t';
				default -> code == 0x115F || code == 0x1160 || code == 0x3164 || code == 0xFFA0;
			};
		}

		private static int fold(int code) {
			if (Character.isWhitespace(code) || Character.isSpaceChar(code)) {
				return ' ';
			}
			if (Character.getType(code) == Character.DASH_PUNCTUATION || code == 0x2212) {
				return '-';
			}
			if (Character.isDigit(code)) {
				return '0' + Character.digit(code, 10);
			}
			int lower = Character.toLowerCase(Character.toUpperCase(code));
			return switch (lower) {
				case 'ø' -> 'o';
				case 'đ' -> 'd';
				case 'ł' -> 'l';
				case 'ı' -> 'i';
				default -> lower;
			};
		}

		private void add(int code, int from, int to, boolean startsCamel) {
			if (size == chars.length) {
				grow(size * 2);
			}
			chars[size] = code;
			start[size] = from;
			end[size] = to;
			camel[size] = startsCamel;
			size++;
		}

		private void extend(int to) {
			if (size > 0) {
				end[size - 1] = to;
			}
		}

		private void grow(int capacity) {
			chars = chars == null ? new int[capacity] : Arrays.copyOf(chars, capacity);
			start = start == null ? new int[capacity] : Arrays.copyOf(start, capacity);
			end = end == null ? new int[capacity] : Arrays.copyOf(end, capacity);
			camel = camel == null ? new boolean[capacity] : Arrays.copyOf(camel, capacity);
		}
	}
}
