package com.aulaquest.community.domain.rules;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Block;
import org.commonmark.node.Code;
import org.commonmark.node.FencedCodeBlock;
import org.commonmark.node.HardLineBreak;
import org.commonmark.node.Image;
import org.commonmark.node.IndentedCodeBlock;
import org.commonmark.node.Link;
import org.commonmark.node.Node;
import org.commonmark.node.SoftLineBreak;
import org.commonmark.node.Text;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.NodeRenderer;
import org.commonmark.renderer.html.HtmlNodeRendererContext;
import org.commonmark.renderer.html.HtmlRenderer;
import org.commonmark.renderer.html.HtmlWriter;

/**
 * El único punto que convierte lo que escribe un usuario de la comunidad en algo que se muestra
 * ({@code AGENTS.md}, "Cómo se trabaja" n.º 7): un parser de Markdown (CommonMark) y una lista de lo permitido,
 * sin revisar el resultado con expresiones regulares.
 *
 * <ul>
 *   <li>El HTML que el autor escribe dentro del Markdown sale como texto ({@code escapeHtml}): nunca etiquetas.</li>
 *   <li>Un enlace, una dirección entre {@code <>} o una referencia se dibuja como enlace solo si su destino, ya
 *       decodificado por el parser (las entidades y las barras invertidas resueltas), es una dirección que
 *       {@code java.net.URI} lee entera y que es {@code http} o {@code https} con servidor, o una ruta de la
 *       aplicación ({@code /…}, sin {@code //} ni nada que el navegador lea como otro servidor; un servidor que {@code URI} no lee, como uno con
 *       guion bajo o con letras fuera de ASCII, también queda como texto). Cualquier
 *       otra cosa ({@code javascript:}, {@code data:}, {@code vbscript:}, con mayúsculas, con espacios o
 *       caracteres de control) deja solo el texto.</li>
 *   <li>Una imagen se dibuja como enlace (con la misma lista), nunca como {@code <img>}: una imagen externa avisa
 *       a un tercero quién lee el hilo.</li>
 *   <li>Todo {@code <a>} lleva {@code rel="nofollow noopener noreferrer"} y ningún otro atributo salvo
 *       {@code href}; sin {@code title}.</li>
 * </ul>
 *
 * <p>El parser corta la profundidad (bloques e inlines anidados): un cuerpo de 30.000 {@code >} o de
 * {@code *a } anidados no desborda la pila al convertirlo; lo que pasa del tope queda como texto.
 *
 * <p>Se convierte al leer: si la regla cambia, vale para todo lo guardado.
 */
public final class CommunityMarkdown {

	/** El tope del extracto del listado, en caracteres. */
	public static final int EXCERPT_LENGTH = 200;
	/** Bloques abiertos a la vez (citas y listas anidadas): más allá, el parser lo toma como texto. */
	static final int MAX_BLOCK_NESTING = 20;
	/** Inlines anidados (énfasis, enlaces): más allá, el parser lo toma como texto. */
	static final int MAX_INLINE_NESTING = 20;
	static final String LINK_REL = "nofollow noopener noreferrer";

	private static final Set<String> WEB_SCHEMES = Set.of("http", "https");
	private static final Parser PARSER = Parser.builder().maxOpenBlockParsers(MAX_BLOCK_NESTING)
			.maxInlineNesting(MAX_INLINE_NESTING).build();
	private static final HtmlRenderer HTML = HtmlRenderer.builder().escapeHtml(true)
			.nodeRendererFactory(SafeLinks::new).build();

	private CommunityMarkdown() {
	}

	/** El Markdown convertido a HTML seguro. Vacío si no hay nada. */
	public static String toHtml(String markdown) {
		if (markdown == null || markdown.isEmpty()) {
			return "";
		}
		return HTML.render(PARSER.parse(markdown));
	}

	/**
	 * Texto plano de hasta {@link #EXCERPT_LENGTH} caracteres, sacado del árbol: el texto de los párrafos, los
	 * enlaces, los énfasis y el código, sin las marcas de Markdown y sin etiquetas (el HTML que escribió el autor
	 * no cuenta). Los saltos y los espacios repetidos son un espacio. Si no entra, termina en {@code …} y mide
	 * justo el tope.
	 */
	public static String excerpt(String markdown) {
		if (markdown == null || markdown.isEmpty()) {
			return "";
		}
		PlainText text = new PlainText();
		PARSER.parse(markdown).accept(text);
		String plain = text.result();
		if (plain.codePointCount(0, plain.length()) <= EXCERPT_LENGTH) {
			return plain;
		}
		int end = plain.offsetByCodePoints(0, EXCERPT_LENGTH - 1);
		return plain.substring(0, end).stripTrailing() + "…";
	}

	/**
	 * El destino de un enlace, si se puede dibujar: {@code http} o {@code https} con servidor, o una ruta que
	 * empieza con {@code /}. La lista es lo permitido: lo que {@code URI} no lee entero se descarta.
	 */
	static boolean allowedDestination(String destination) {
		if (destination == null || destination.isEmpty()) {
			return false;
		}
		URI uri;
		try {
			uri = new URI(destination);
		} catch (URISyntaxException notAUri) {
			return false;
		}
		String scheme = uri.getScheme();
		if (scheme == null) {
			// Una ruta de la aplicación: empieza con una sola barra y no trae servidor (//otro.test).
			return uri.getRawAuthority() == null && uri.getRawPath() != null && uri.getRawPath().startsWith("/")
					&& !uri.getRawPath().startsWith("//");
		}
		return WEB_SCHEMES.contains(scheme.toLowerCase(Locale.ROOT)) && uri.getHost() != null;
	}

	/**
	 * Dibuja {@code Link} e {@code Image} con la lista de arriba. Va antes que el renderizador del núcleo, que
	 * no vuelve a ver ninguno de los dos.
	 */
	private static final class SafeLinks implements NodeRenderer {

		private final HtmlNodeRendererContext context;
		private final HtmlWriter html;
		/** Un enlace dentro de otro no se anida: lo de adentro es solo texto. */
		private int insideLink;

		SafeLinks(HtmlNodeRendererContext context) {
			this.context = context;
			this.html = context.getWriter();
		}

		@Override
		public Set<Class<? extends Node>> getNodeTypes() {
			return Set.of(Link.class, Image.class);
		}

		@Override
		public void render(Node node) {
			String destination = node instanceof Link link ? link.getDestination() : ((Image) node).getDestination();
			if (insideLink > 0 || !allowedDestination(destination)) {
				renderChildren(node);
				return;
			}
			Map<String, String> attributes = new LinkedHashMap<>();
			attributes.put("href", context.encodeUrl(destination));
			attributes.put("rel", LINK_REL);
			html.tag("a", attributes);
			insideLink++;
			try {
				renderChildren(node);
			} finally {
				insideLink--;
			}
			html.tag("/a");
		}

		private void renderChildren(Node parent) {
			for (Node child = parent.getFirstChild(); child != null; child = child.getNext()) {
				context.render(child);
			}
		}
	}

	/** El texto de un árbol: sin marcas, sin etiquetas, con un espacio entre bloques y entre líneas. */
	private static final class PlainText extends AbstractVisitor {

		private final StringBuilder out = new StringBuilder();

		String result() {
			return out.toString().replaceAll("\\s+", " ").strip();
		}

		@Override
		public void visit(Text text) {
			out.append(text.getLiteral());
		}

		@Override
		public void visit(Code code) {
			out.append(code.getLiteral());
		}

		@Override
		public void visit(FencedCodeBlock block) {
			out.append(' ').append(block.getLiteral()).append(' ');
		}

		@Override
		public void visit(IndentedCodeBlock block) {
			out.append(' ').append(block.getLiteral()).append(' ');
		}

		@Override
		public void visit(SoftLineBreak softLineBreak) {
			out.append(' ');
		}

		@Override
		public void visit(HardLineBreak hardLineBreak) {
			out.append(' ');
		}

		/** Un espacio después de cada bloque (párrafo, título, ítem, cita): "# Hola
Chau" no es "HolaChau". */
		@Override
		protected void visitChildren(Node parent) {
			for (Node child = parent.getFirstChild(); child != null; child = child.getNext()) {
				child.accept(this);
				if (child instanceof Block) {
					out.append(' ');
				}
			}
		}
	}
}
