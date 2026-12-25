package com.aulaquest.platform.infrastructure.security;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.util.unit.DataSize;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.util.ServletRequestPathUtils;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * Qué cuerpo se acepta. Tamaño: 413 si {@code Content-Length} pasa el tope, sin leer nada, y si no, 413 cuando lo
 * leído lo pasa (cuerpo por partes, o un largo declarado que miente). No guarda el cuerpo: cuenta lo que otros
 * leen. Formularios ({@code application/x-www-form-urlencoded}): 415, porque ningún endpoint los usa y Tomcat los
 * lee al pedirle un parámetro, por fuera de la cuenta.
 *
 * <p>Va en la cadena de seguridad, así que antes de él nadie puede leer el cuerpo: por eso el filtro de
 * formularios de Spring está apagado. El error que la lectura cortada provoca más adelante lo convierte en 413
 * {@link BodyLimitExceptionResolver}, lo haya envuelto quien lo haya envuelto.
 */
class BodyLimitFilter extends OncePerRequestFilter {

	/** Atributo del pedido: se cortó la lectura porque el cuerpo pasa del tope. */
	static final String EXCEEDED = BodyLimitFilter.class.getName() + ".exceeded";

	/**
	 * Las únicas rutas con un tope propio; las demás usan el configurado. Guardar archivos de un práctico lleva
	 * hasta 4 MiB de contenido más lo que agrega JSON ({@code docs/specs/practical/plan.md}, "Contratos"); un archivo del
	 * material, hasta 20 MiB ({@code docs/specs/courses-contenidos/plan.md}).
	 */
	private static final List<Route> LARGER = List.of(
			new Route(HttpMethod.PUT, "/api/v1/practical/attempts/{attemptId}/workspace", DataSize.ofMegabytes(5)),
			new Route(HttpMethod.POST, "/api/v1/courses/sections/{id}/files", DataSize.ofMegabytes(20)));

	private final long maxBytes;
	private final HandlerExceptionResolver errors;

	BodyLimitFilter(DataSize max, HandlerExceptionResolver errors) {
		if (max.toBytes() < 1) {
			throw new IllegalArgumentException("El tope del cuerpo es positivo.");
		}
		this.maxBytes = max.toBytes();
		this.errors = errors;
	}

	static ProblemException tooLarge() {
		return new ProblemException(ProblemType.PAYLOAD_TOO_LARGE, "El cuerpo del pedido es demasiado grande.");
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		if (isForm(request.getContentType())) {
			errors.resolveException(request, response, null, new ProblemException(ProblemType.UNSUPPORTED_MEDIA_TYPE,
					"No se aceptan formularios: el cuerpo se manda como JSON."));
			return;
		}
		long limit = limitFor(request);
		if (request.getContentLengthLong() > limit) {
			errors.resolveException(request, response, null, tooLarge());
			return;
		}
		chain.doFilter(new Limited(request, limit), response);
	}

	/** El tipo sin sus parámetros, comparado como lo hacen Tomcat y Spring. */
	private static boolean isForm(String contentType) {
		if (contentType == null) {
			return false;
		}
		int parameters = contentType.indexOf(';');
		String type = parameters < 0 ? contentType : contentType.substring(0, parameters);
		return type.strip().equalsIgnoreCase(MediaType.APPLICATION_FORM_URLENCODED_VALUE);
	}

	private long limitFor(HttpServletRequest request) {
		var path = ServletRequestPathUtils.parseAndCache(request).pathWithinApplication();
		return LARGER.stream()
				.filter(route -> route.method.matches(request.getMethod()) && route.pattern.matches(path))
				.mapToLong(route -> Math.max(maxBytes, route.max.toBytes()))
				.findFirst()
				.orElse(maxBytes);
	}

	private record Route(HttpMethod method, PathPattern pattern, DataSize max) {

		Route(HttpMethod method, String pattern, DataSize max) {
			this(method, PathPatternParser.defaultInstance.parse(pattern), max);
		}
	}

	private static final class Limited extends HttpServletRequestWrapper {

		private final long limit;
		private ServletInputStream stream;

		Limited(HttpServletRequest request, long limit) {
			super(request);
			this.limit = limit;
		}

		@Override
		public ServletInputStream getInputStream() throws IOException {
			if (stream == null) {
				stream = new Counting(super.getInputStream(), this, limit);
			}
			return stream;
		}

		@Override
		public BufferedReader getReader() throws IOException {
			String encoding = getCharacterEncoding();
			return new BufferedReader(new InputStreamReader(getInputStream(),
					encoding == null ? StandardCharsets.ISO_8859_1.name() : encoding));
		}
	}

	private static final class Counting extends ServletInputStream {

		private final ServletInputStream in;
		private final HttpServletRequest request;
		private final long limit;
		private long read;

		Counting(ServletInputStream in, HttpServletRequest request, long limit) {
			this.in = in;
			this.request = request;
			this.limit = limit;
		}

		@Override
		public int read() throws IOException {
			int value = in.read();
			count(value < 0 ? 0 : 1);
			return value;
		}

		@Override
		public int read(byte[] buffer, int offset, int length) throws IOException {
			int bytes = in.read(buffer, offset, length);
			count(Math.max(0, bytes));
			return bytes;
		}

		private void count(int bytes) {
			read += bytes;
			if (read > limit) {
				request.setAttribute(EXCEEDED, Boolean.TRUE);
				throw tooLarge();
			}
		}

		@Override
		public int available() throws IOException {
			return in.available();
		}

		@Override
		public boolean isFinished() {
			return in.isFinished();
		}

		@Override
		public boolean isReady() {
			return in.isReady();
		}

		@Override
		public void setReadListener(ReadListener listener) {
			in.setReadListener(listener);
		}
	}
}
