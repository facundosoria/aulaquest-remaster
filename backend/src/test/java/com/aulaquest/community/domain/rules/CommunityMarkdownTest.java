package com.aulaquest.community.domain.rules;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Criterios 12 a 14. Cada forma de romper el conversor es un caso, y el resultado se revisa con un parser de HTML
 * (jsoup) contra la lista de etiquetas y atributos permitidos, no con expresiones regulares.
 */
class CommunityMarkdownTest {

	private static final Set<String> TAGS = Set.of("p", "em", "strong", "code", "pre", "blockquote", "ul", "ol", "li",
			"h1", "h2", "h3", "h4", "h5", "h6", "hr", "br", "a");
	private static final Set<String> LINK_ATTRIBUTES = Set.of("href", "rel");

	/** Criterio 12: cada forma de colar contenido activo. */
	static Stream<Arguments> formasDeRomperlo() {
		return Stream.of(
				Arguments.of("script", "<script>alert(1)</script>"),
				Arguments.of("img con onerror", "<img src=x onerror=alert(1)>"),
				Arguments.of("svg con onload", "<svg onload=alert(1)>"),
				Arguments.of("javascript:", "[a](javascript:alert(1))"),
				Arguments.of("JaVaScRiPt:", "[a](JaVaScRiPt:alert(1))"),
				Arguments.of("javascript con entidad", "[a](java&#115;cript:alert(1))"),
				Arguments.of("javascript con entidad hexa", "[a](&#x6A;avascript:alert(1))"),
				Arguments.of("javascript con espacio antes", "[a]( javascript:alert(1))"),
				Arguments.of("javascript entre pico", "[a](<javascript:alert(1)>)"),
				Arguments.of("javascript con tabulación por entidad", "[a](&#9;javascript:alert(1))"),
				Arguments.of("javascript con salto por entidad", "[a](java&#10;script:alert(1))"),
				Arguments.of("autoenlace javascript", "<javascript:alert(1)>"),
				Arguments.of("data:", "[a](data:text/html;base64,PHNjcmlwdD5hbGVydCgxKTwvc2NyaXB0Pg==)"),
				Arguments.of("vbscript:", "[a](vbscript:msgbox(1))"),
				Arguments.of("referencia a javascript", "[a][r]\n\n[r]: javascript:alert(1)"),
				Arguments.of("referencia con entidad", "[a][r]\n\n[r]: java&#115;cript:alert(1)"),
				Arguments.of("imagen externa", "![x](https://ejemplo.test/a.png)"),
				Arguments.of("imagen javascript", "![x](javascript:alert(1))"),
				Arguments.of("imagen dentro de un enlace", "[![x](https://ejemplo.test/a.png)](https://ejemplo.test/b)"),
				Arguments.of("a con href javascript", "<a href=\"javascript:alert(1)\">x</a>"),
				Arguments.of("iframe", "<iframe src=\"javascript:alert(1)\"></iframe>"),
				Arguments.of("comentario html", "<!-- <script>alert(1)</script> -->"),
				Arguments.of("bloque html", "<div onclick=\"alert(1)\">\nhola\n</div>"),
				Arguments.of("entidades de etiquetas", "&lt;script&gt;alert(1)&lt;/script&gt;"),
				Arguments.of("servidor con //", "[a](//evil.test/x)"),
				Arguments.of("barra invertida", "[a](/\\evil.test/x)"),
				Arguments.of("esquema file", "[a](file:///etc/passwd)"),
				Arguments.of("esquema mailto", "[a](mailto:alguien@ejemplo.test)"),
				Arguments.of("http sin servidor", "[a](http:alert(1))"),
				Arguments.of("ruta relativa sin barra", "[a](alert(1))"),
				Arguments.of("porcentaje que arma javascript", "[a](%6Aavascript:alert(1))"),
				Arguments.of("comillas para salir del atributo", "[a](https://ejemplo.test/\" onmouseover=\"alert(1))"),
				Arguments.of("menor dentro del destino", "[a](<https://ejemplo.test/<b>>)"),
				Arguments.of("título con comillas", "[a](https://ejemplo.test \"x\" onmouseover=\"alert(1)\")"),
				Arguments.of("info del bloque de código", "```x\" onmouseover=\"alert(1)\ncodigo\n```"),
				Arguments.of("texto del enlace con html", "[<img src=x onerror=alert(1)>](https://ejemplo.test)"));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("formasDeRomperlo")
	void ninguna_forma_de_romperlo_deja_contenido_activo(String forma, String markdown) {
		String html = CommunityMarkdown.toHtml(markdown);

		soloLoPermitido(html);
		assertThat(Jsoup.parseBodyFragment(html).select("img, script, svg, iframe, style, div")).isEmpty();
	}

	/** El HTML del autor se ve como texto: el que lo lee ve lo que escribió, no una etiqueta. */
	@Test
	void el_html_del_autor_se_muestra_como_texto() {
		Document documento = Jsoup.parseBodyFragment(CommunityMarkdown.toHtml("<script>alert(1)</script>"));

		assertThat(documento.select("script")).isEmpty();
		assertThat(documento.body().text()).isEqualTo("<script>alert(1)</script>");
	}

	/** Un enlace que no está en la lista deja el texto, sin enlace. */
	@Test
	void un_enlace_fuera_de_la_lista_deja_solo_el_texto() {
		Document documento = Jsoup.parseBodyFragment(CommunityMarkdown.toHtml("[ver apunte](javascript:alert(1))"));

		assertThat(documento.select("a")).isEmpty();
		assertThat(documento.body().text()).isEqualTo("ver apunte");
	}

	/** Una imagen se dibuja como enlace, con su texto alternativo. */
	@Test
	void una_imagen_es_un_enlace() {
		Document documento = Jsoup.parseBodyFragment(CommunityMarkdown.toHtml("![diagrama](https://ejemplo.test/a.png)"));

		assertThat(documento.select("img")).isEmpty();
		assertThat(documento.select("a")).singleElement().satisfies(a -> {
			assertThat(a.attr("href")).isEqualTo("https://ejemplo.test/a.png");
			assertThat(a.text()).isEqualTo("diagrama");
		});
	}

	@Test
	void un_enlace_dentro_de_otro_no_se_anida() {
		Document documento = Jsoup.parseBodyFragment(
				CommunityMarkdown.toHtml("[![x](https://ejemplo.test/a.png)](https://ejemplo.test/b)"));

		assertThat(documento.select("a")).singleElement().satisfies(a -> assertThat(a.attr("href"))
				.isEqualTo("https://ejemplo.test/b"));
	}

	/** Criterio 13. */
	@Test
	void los_enlaces_permitidos_llevan_rel() {
		String html = CommunityMarkdown.toHtml("[apunte](https://ejemplo.test/apunte) y [tema](/community/posts/12)");

		List<Element> enlaces = Jsoup.parseBodyFragment(html).select("a");
		assertThat(enlaces).extracting(a -> a.attr("href"))
				.containsExactly("https://ejemplo.test/apunte", "/community/posts/12");
		assertThat(enlaces).allSatisfy(a -> assertThat(a.attr("rel")).isEqualTo("nofollow noopener noreferrer"));
		soloLoPermitido(html);
	}

	/** El esquema se compara sin mirar mayúsculas: HTTPS:// es lo mismo que https://. */
	@Test
	void el_esquema_se_compara_sin_mayusculas() {
		Document documento = Jsoup.parseBodyFragment(CommunityMarkdown.toHtml("[a](HTTPS://Ejemplo.test/x) [b](Http://ejemplo.test/y)"));

		assertThat(documento.select("a")).extracting(a -> a.attr("href"))
				.containsExactly("HTTPS://Ejemplo.test/x", "Http://ejemplo.test/y");
	}

	@Test
	void una_direccion_entre_picos_es_un_enlace() {
		Document documento = Jsoup.parseBodyFragment(CommunityMarkdown.toHtml("<https://ejemplo.test/a?x=1&y=2>"));

		assertThat(documento.select("a")).singleElement().satisfies(a -> {
			assertThat(a.attr("href")).isEqualTo("https://ejemplo.test/a?x=1&y=2");
			assertThat(a.attr("rel")).isEqualTo("nofollow noopener noreferrer");
		});
	}

	@Test
	void el_markdown_comun_se_convierte() {
		String html = CommunityMarkdown.toHtml("# Título\n\nUn **énfasis**, *otro* y `código`.\n\n- uno\n- dos\n\n> cita\n\n```java\nint a;\n```");

		Document documento = Jsoup.parseBodyFragment(html);
		assertThat(documento.select("h1").text()).isEqualTo("Título");
		assertThat(documento.select("strong").text()).isEqualTo("énfasis");
		assertThat(documento.select("em").text()).isEqualTo("otro");
		assertThat(documento.select("li")).hasSize(2);
		assertThat(documento.select("blockquote").text()).isEqualTo("cita");
		assertThat(documento.select("pre > code").attr("class")).isEqualTo("language-java");
		soloLoPermitido(html);
	}

	@Test
	void sin_texto_no_hay_html() {
		assertThat(CommunityMarkdown.toHtml(null)).isEmpty();
		assertThat(CommunityMarkdown.toHtml("")).isEmpty();
	}

	/**
	 * Un cuerpo de 30.000 caracteres armado para anidar lo más posible no desborda la pila ni tarda: el parser
	 * corta la profundidad y el resto queda como texto. Sale HTML permitido.
	 */
	static Stream<Arguments> cuerposQueAnidan() {
		return Stream.of(
				Arguments.of("citas", cortado(">".repeat(30_000))),
				Arguments.of("citas con texto", cortado("> ".repeat(15_000) + "hola")),
				Arguments.of("listas", cortado("- ".repeat(15_000) + "hola")),
				Arguments.of("listas numeradas", cortado("1. ".repeat(10_000) + "hola")),
				Arguments.of("énfasis abiertos", cortado("*a ".repeat(10_000))),
				Arguments.of("énfasis cerrados", cortado("*a ".repeat(5_000) + "a* ".repeat(5_000))),
				Arguments.of("negritas anidadas", cortado("**a ".repeat(7_500) + "a** ".repeat(7_500))),
				Arguments.of("corchetes", cortado("[".repeat(30_000))),
				Arguments.of("enlaces", cortado("[a](".repeat(7_500))),
				Arguments.of("enlaces dentro de enlaces", cortado("[a ".repeat(7_500) + "](https://ejemplo.test)".repeat(7_500))),
				Arguments.of("imágenes", cortado("![".repeat(15_000))),
				Arguments.of("acentos graves", cortado("`".repeat(30_000))),
				Arguments.of("barras", cortado("\\".repeat(30_000))),
				Arguments.of("menores", cortado("<".repeat(30_000))),
				Arguments.of("referencias", cortado("[a]: https://ejemplo.test\n".repeat(1_000))));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("cuerposQueAnidan")
	void un_cuerpo_que_anida_no_desborda_la_pila(String forma, String markdown) throws Exception {
		assertThat(markdown.length()).isLessThanOrEqualTo(30_000);

		// En una pila corta (256 KB, la cuarta parte de la de un hilo de Tomcat): si el árbol se anidara sin tope, se desborda.
		String[] resultado = new String[2];
		Throwable[] fallo = new Throwable[1];
		Thread hilo = new Thread(null, () -> {
			try {
				resultado[0] = CommunityMarkdown.toHtml(markdown);
				resultado[1] = CommunityMarkdown.excerpt(markdown);
			} catch (Throwable e) {
				fallo[0] = e;
			}
		}, "pila-corta", 256 * 1024);
		hilo.start();
		hilo.join(30_000);

		assertThat(fallo[0]).as("al convertir " + forma).isNull();
		soloLoPermitido(resultado[0]);
		assertThat(resultado[1].codePointCount(0, resultado[1].length())).isLessThanOrEqualTo(200);
	}

	/** Hasta lo que admite un cuerpo (30.000 caracteres): la forma se repite y se corta ahí. */
	private static String cortado(String markdown) {
		return markdown.substring(0, Math.min(markdown.length(), ContentLimits.MAX_BODY));
	}

	/** Criterio 14. */
	@Test
	void el_extracto_de_un_cuerpo_de_30000_caracteres_es_texto_plano_de_hasta_200() {
		String markdown = ("# Título **fuerte** con [enlace](https://ejemplo.test) y `código` <b>html</b>\n\n"
				+ "- ítem con *énfasis* y ![imagen](https://ejemplo.test/a.png)\n\n> cita\n\n").repeat(400);
		markdown = markdown.substring(0, 30_000);

		String extracto = CommunityMarkdown.excerpt(markdown);

		assertThat(extracto.codePointCount(0, extracto.length())).isEqualTo(200);
		assertThat(extracto).startsWith("Título fuerte con enlace y código html ítem con énfasis y imagen cita Título")
				.endsWith("…").doesNotContain("*", "#", "`", "<", ">", "[", "]", "(", "\n");
	}

	@Test
	void el_extracto_corto_queda_entero() {
		assertThat(CommunityMarkdown.excerpt("# Hola\n\nUn **mundo**\ncon [enlace](https://x.test)."))
				.isEqualTo("Hola Un mundo con enlace.");
	}

	@Test
	void el_extracto_no_lleva_etiquetas_ni_el_html_del_autor() {
		assertThat(CommunityMarkdown.excerpt("<script>alert(1)</script>\n\nTexto <b>fuerte</b> y <img src=x onerror=alert(1)>"))
				.isEqualTo("Texto fuerte y");
	}

	/** Cada punto de código es un carácter: un emoji no se parte al cortar. */
	@Test
	void el_extracto_cuenta_caracteres_y_no_parte_un_emoji() {
		String extracto = CommunityMarkdown.excerpt("😀".repeat(500));

		assertThat(extracto.codePointCount(0, extracto.length())).isEqualTo(200);
		assertThat(extracto).isEqualTo("😀".repeat(199) + "…");
		assertThat(extracto.codePoints().allMatch(cp -> cp == 0x1F600 || cp == '…')).isTrue();
	}

	@Test
	void un_extracto_de_justo_200_no_se_corta() {
		assertThat(CommunityMarkdown.excerpt("a".repeat(200))).isEqualTo("a".repeat(200));
		assertThat(CommunityMarkdown.excerpt("a".repeat(201))).isEqualTo("a".repeat(199) + "…");
	}

	@Test
	void el_extracto_sin_texto_es_vacio() {
		assertThat(CommunityMarkdown.excerpt(null)).isEmpty();
		assertThat(CommunityMarkdown.excerpt("")).isEmpty();
		assertThat(CommunityMarkdown.excerpt("---")).isEmpty();
	}

	/** Todo lo que sale es una etiqueta de la lista y los atributos de la lista, con jsoup y no con expresiones regulares. */
	private static void soloLoPermitido(String html) {
		Document documento = Jsoup.parseBodyFragment(html);
		for (Element element : documento.body().getAllElements()) {
			if (element == documento.body()) {
				continue;
			}
			String tag = element.normalName();
			assertThat(TAGS).as("etiqueta <%s> en %s", tag, html).contains(tag);
			for (Attribute attribute : element.attributes()) {
				String name = attribute.getKey();
				switch (tag) {
					case "a" -> {
						assertThat(LINK_ATTRIBUTES).as("atributo %s de <a> en %s", name, html).contains(name);
						if (name.equals("href")) {
							assertThat(destinoPermitido(attribute.getValue())).as("href %s en %s", attribute.getValue(), html)
									.isTrue();
						} else {
							assertThat(attribute.getValue()).isEqualTo("nofollow noopener noreferrer");
						}
					}
					case "code" -> {
						assertThat(name).as("atributo de <code> en %s", html).isEqualTo("class");
						assertThat(attribute.getValue()).as("clase de <code> en %s", html).startsWith("language-");
					}
					case "ol" -> assertThat(name).as("atributo de <ol> en %s", html).isEqualTo("start");
					default -> assertThat(name).as("<%s> no lleva atributos: %s en %s", tag, name, html).isEmpty();
				}
			}
			if (tag.equals("a")) {
				assertThat(element.attr("rel")).as("todo enlace lleva rel en %s", html)
						.isEqualTo("nofollow noopener noreferrer");
			}
		}
	}

	private static boolean destinoPermitido(String href) {
		String minusculas = href.toLowerCase(java.util.Locale.ROOT);
		boolean web = minusculas.startsWith("http://") || minusculas.startsWith("https://");
		boolean ruta = href.startsWith("/") && !href.startsWith("//") && !href.startsWith("/\\");
		boolean limpio = href.chars().noneMatch(c -> c <= 0x20 || c == 0x7F || c == '"' || c == '<' || c == '>');
		return (web || ruta) && limpio;
	}
}
