package com.aulaquest.platform.infrastructure.json;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.regex.Pattern;

import com.aulaquest.platform.spi.json.LoneSurrogate;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.core.SerializableString;
import tools.jackson.core.TokenStreamContext;
import tools.jackson.core.exc.StreamReadException;
import tools.jackson.core.sym.PropertyNameMatcher;
import tools.jackson.core.util.JsonParserDelegate;

/**
 * Mira cada texto y cada nombre de campo a medida que se leen, sin guardar el cuerpo: con U+0000 ({@code PLAN.md} §11
 * n.º 221) o con un surrogate suelto ({@link LoneSurrogate}, n.º 670), la lectura falla y el pedido es 400.
 *
 * <p>Todo lo que avanza el parser pasa por {@link #nextToken()}. {@link JsonParserDelegate} manda cada método de
 * avance directo al parser envuelto, así que acá se redefinen todos: uno que faltara sería un hueco. Los demás
 * ({@code nextStringValue}, {@code nextIntValue}...) no los redefine el delegado y ya pasan por {@code nextToken}.
 */
class NulRejectingParser extends JsonParserDelegate {

	/** Los nombres de campo que se pueden repetir en un error: cualquier otro puede ser texto de la persona. */
	private static final Pattern NAMEABLE = Pattern.compile("[A-Za-z0-9_]{1,40}");

	private static final int MAX_PATH = 200;

	NulRejectingParser(JsonParser delegate) {
		super(delegate);
	}

	@Override
	public JsonToken nextToken() {
		JsonToken token = delegate.nextToken();
		if (token == JsonToken.VALUE_STRING || token == JsonToken.PROPERTY_NAME) {
			check(delegate.getString());
		}
		return token;
	}

	private void check(String text) {
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c == '\0') {
				throw new StreamReadException(this, "Un texto trae el carácter nulo (U+0000), que no se puede guardar");
			}
			if (Character.isSurrogate(c)) {
				if (!Character.isHighSurrogate(c) || i + 1 == text.length() || !Character.isLowSurrogate(text.charAt(i + 1))) {
					throw new LoneSurrogate(this, path(delegate.streamReadContext()));
				}
				i++;
			}
		}
	}

	/**
	 * El camino desde la raíz, hasta el primer nombre que no se puede repetir o hasta {@link #MAX_PATH} caracteres:
	 * sin el nombre de un nivel de arriba, lo de abajo no se puede ubicar. Un solo recorrido, y se deja de armar al
	 * llegar al tope: el anidamiento lo elige quien manda el pedido.
	 */
	private static String path(TokenStreamContext leaf) {
		Deque<TokenStreamContext> levels = new ArrayDeque<>();
		for (TokenStreamContext level = leaf; level != null && !level.inRoot(); level = level.getParent()) {
			levels.push(level);
		}
		StringBuilder path = new StringBuilder();
		for (TokenStreamContext level : levels) {
			String step;
			if (level.inArray()) {
				step = "[" + level.getCurrentIndex() + "]";
			} else {
				String name = level.currentName();
				if (name == null || !NAMEABLE.matcher(name).matches()) {
					break;
				}
				step = path.isEmpty() ? name : "." + name;
			}
			if (path.length() + step.length() > MAX_PATH) {
				break;
			}
			path.append(step);
		}
		return path.toString();
	}

	@Override
	public JsonToken nextValue() {
		JsonToken token = nextToken();
		return token == JsonToken.PROPERTY_NAME ? nextToken() : token;
	}

	@Override
	public String nextName() {
		return nextToken() == JsonToken.PROPERTY_NAME ? currentName() : null;
	}

	@Override
	public boolean nextName(SerializableString name) {
		return nextToken() == JsonToken.PROPERTY_NAME && name.getValue().equals(currentName());
	}

	@Override
	public int nextNameMatch(PropertyNameMatcher matcher) {
		JsonToken token = nextToken();
		if (token == JsonToken.PROPERTY_NAME) {
			return matcher.matchName(currentName());
		}
		return token == JsonToken.END_OBJECT ? PropertyNameMatcher.MATCH_END_OBJECT
				: PropertyNameMatcher.MATCH_ODD_TOKEN;
	}

	/** También lo que se saltea (un campo desconocido) se mira: el delegado lo saltearía sin pasar por acá. */
	@Override
	public JsonParser skipChildren() {
		JsonToken current = currentToken();
		if (current != JsonToken.START_OBJECT && current != JsonToken.START_ARRAY) {
			return this;
		}
		int open = 1;
		for (JsonToken token = nextToken(); token != null; token = nextToken()) {
			if (token.isStructStart()) {
				open++;
			} else if (token.isStructEnd() && --open == 0) {
				break;
			}
		}
		return this;
	}
}
