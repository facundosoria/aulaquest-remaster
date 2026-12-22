package com.aulaquest.platform.api.error;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.core.ObjectReadContext;
import tools.jackson.core.json.JsonFactory;

/**
 * El carácter U+0000 no entra en ninguna columna de texto de PostgreSQL: ningún cuerpo JSON que lo traiga, en un
 * valor o en el nombre de un campo y a cualquier profundidad, llega a un controller ({@code PLAN.md} §11 n.º 221).
 * Se mira con un parser, sobre el cuerpo entero y antes de convertirlo, así que vale igual para un record, un
 * {@code Object} o un árbol. Un cuerpo mal formado sigue de largo: lo rechaza quien lo convierte.
 *
 * <p>No es un {@code @ControllerAdvice} por sí solo: lo es {@link GlobalExceptionHandler}, el único, que la
 * extiende. Los parámetros de la URL los mira {@code StorableParameters}. No pasa por acá el resultado del worker de
 * corrección, que se lee a mano: la salida de un programa puede traer el carácter y se le saca al guardarla.
 */
public abstract class UnstorableTextAdvice extends RequestBodyAdviceAdapter {

	private static final JsonFactory JSON = new JsonFactory();

	@Override
	public boolean supports(MethodParameter parameter, Type targetType,
			Class<? extends HttpMessageConverter<?>> converterType) {
		return true;
	}

	@Override
	public HttpInputMessage beforeBodyRead(HttpInputMessage message, MethodParameter parameter, Type targetType,
			Class<? extends HttpMessageConverter<?>> converterType) throws IOException {
		byte[] body = message.getBody().readAllBytes();
		if (hasNul(body)) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"El cuerpo tiene un carácter nulo (U+0000), que no se puede guardar.");
		}
		return new HttpInputMessage() {
			@Override
			public InputStream getBody() {
				return new ByteArrayInputStream(body);
			}

			@Override
			public HttpHeaders getHeaders() {
				return message.getHeaders();
			}
		};
	}

	private static boolean hasNul(byte[] body) {
		try (JsonParser parser = JSON.createParser(ObjectReadContext.empty(), body)) {
			for (JsonToken token = parser.nextToken(); token != null; token = parser.nextToken()) {
				if ((token == JsonToken.VALUE_STRING || token == JsonToken.PROPERTY_NAME)
						&& parser.getString().indexOf('\0') >= 0) {
					return true;
				}
			}
		} catch (JacksonException notJson) {
			return false;
		}
		return false;
	}
}
