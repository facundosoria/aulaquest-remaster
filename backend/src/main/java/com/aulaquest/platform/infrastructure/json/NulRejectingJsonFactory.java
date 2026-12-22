package com.aulaquest.platform.infrastructure.json;

import java.io.DataInput;
import java.io.InputStream;
import java.io.Reader;

import com.aulaquest.platform.spi.json.NulText;
import tools.jackson.core.JsonParser;
import tools.jackson.core.ObjectReadContext;
import tools.jackson.core.io.IOContext;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.core.json.JsonFactoryBuilder;
import tools.jackson.databind.DeserializationContext;

/**
 * La fábrica de la que salen todos los parsers del {@code JsonMapper} de la aplicación: los envuelve en
 * {@link NulRejectingParser}. Los cinco {@code _createParser} son por donde pasan todos los {@code createParser}, sea
 * el origen bytes, caracteres o un flujo, así que el juego de caracteres del pedido no cambia nada.
 */
class NulRejectingJsonFactory extends JsonFactory {

	private static final long serialVersionUID = 1L;

	NulRejectingJsonFactory(JsonFactoryBuilder builder) {
		super(builder);
	}

	private NulRejectingJsonFactory(NulRejectingJsonFactory source) {
		super(source);
	}

	@Override
	public JsonFactory copy() {
		return new NulRejectingJsonFactory(this);
	}

	@Override
	protected JsonParser _createParser(ObjectReadContext context, IOContext io, InputStream in) {
		return guard(context, super._createParser(context, io, in));
	}

	@Override
	protected JsonParser _createParser(ObjectReadContext context, IOContext io, Reader reader) {
		return guard(context, super._createParser(context, io, reader));
	}

	@Override
	protected JsonParser _createParser(ObjectReadContext context, IOContext io, byte[] data, int offset, int length) {
		return guard(context, super._createParser(context, io, data, offset, length));
	}

	@Override
	protected JsonParser _createParser(ObjectReadContext context, IOContext io, char[] data, int offset, int length,
			boolean recyclable) {
		return guard(context, super._createParser(context, io, data, offset, length, recyclable));
	}

	@Override
	protected JsonParser _createParser(ObjectReadContext context, IOContext io, DataInput input) {
		return guard(context, super._createParser(context, io, input));
	}

	private static JsonParser guard(ObjectReadContext context, JsonParser parser) {
		if (context instanceof DeserializationContext reading
				&& Boolean.TRUE.equals(reading.getAttribute(NulText.ALLOWED))) {
			return parser;
		}
		return new NulRejectingParser(parser);
	}
}
