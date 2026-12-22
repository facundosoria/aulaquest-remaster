package com.aulaquest.platform.infrastructure.json;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.core.SerializableString;
import tools.jackson.core.exc.StreamReadException;
import tools.jackson.core.sym.PropertyNameMatcher;
import tools.jackson.core.util.JsonParserDelegate;

/**
 * Mira cada texto y cada nombre de campo a medida que se leen, sin guardar el cuerpo: con U+0000, la lectura falla y
 * el pedido es 400 ({@code PLAN.md} §11 n.º 221).
 *
 * <p>Todo lo que avanza el parser pasa por {@link #nextToken()}. {@link JsonParserDelegate} manda cada método de
 * avance directo al parser envuelto, así que acá se redefinen todos: uno que faltara sería un hueco. Los demás
 * ({@code nextStringValue}, {@code nextIntValue}...) no los redefine el delegado y ya pasan por {@code nextToken}.
 */
class NulRejectingParser extends JsonParserDelegate {

	NulRejectingParser(JsonParser delegate) {
		super(delegate);
	}

	@Override
	public JsonToken nextToken() {
		JsonToken token = delegate.nextToken();
		if ((token == JsonToken.VALUE_STRING || token == JsonToken.PROPERTY_NAME)
				&& delegate.getString().indexOf('\0') >= 0) {
			throw new StreamReadException(this, "Un texto trae el carácter nulo (U+0000), que no se puede guardar");
		}
		return token;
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
