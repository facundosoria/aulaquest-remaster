package com.aulaquest.platform.infrastructure.json;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import com.aulaquest.platform.spi.json.LoneSurrogate;
import com.aulaquest.platform.spi.json.NulText;
import org.junit.jupiter.api.Test;
import tools.jackson.core.exc.StreamReadException;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** El medio emoji se ve en un record, un mapa, una lista o un árbol, y el error dice dónde sin repetir el texto. Un medio emoji escapado en
 * un nombre de campo lo rechaza Jackson antes, con su propio error. */
class LoneSurrogateTest {

	private record Sonda(String name, List<Map<String, String>> options, JsonNode tree) {
	}

	private final JsonMapper json = JsonMapper.builder(new NulRejectingJsonFactory(JsonFactory.builder())).build();

	@Test
	void un_surrogate_suelto_se_rechaza_en_cualquier_lugar_y_se_dice_donde() {
		Map.of("{\"name\":\"a\\ud83d\"}", "name",
				"{\"name\":\"\\udc00a\"}", "name",
				"{\"name\":\"\\ud83d\\ud83d\\ude00\"}", "name",
				"{\"options\":[{\"text\":\"a\"},{\"text\":\"\\ud83d\"}]}", "options[1].text",
				"{\"tree\":{\"a\":[[\"\\ud83d\"]]}}", "tree.a[0][0]",
				"{\"tree\":{\"a\":{\"x\udc00\":1}}}", "tree.a",
				"{\"tree\":{\"con espacio\":{\"b\":\"\\ud83d\"}}}", "tree",
				"{\"desconocido\":[\"\\ud83d\"]}", "desconocido[0]",
				"\"\\ud83d\"", "",
				"{\"name\":\"\\udc00\\udc00\"}", "name")
				.forEach((cuerpo, campo) -> assertThatThrownBy(() -> json.readValue(cuerpo,
						(Class<?>) (cuerpo.startsWith("{") ? Sonda.class : Object.class)))
						.as(cuerpo).satisfies(error -> assertThat(rootLoneSurrogate(error).field()).isEqualTo(campo)));
		assertThatThrownBy(() -> json.readTree("[\"\\ud83d\"]")).isInstanceOf(LoneSurrogate.class);
		// Escapado en un nombre lo rechaza Jackson antes de llegar al control, con su error: igual no se lee.
		assertThatThrownBy(() -> json.readTree("{\"x\\udc00\":1}")).isInstanceOf(StreamReadException.class);
	}

	/** El anidamiento lo elige quien manda: el camino se corta en 200, entre nombres, y armarlo cuesta lo que leer. */
	@Test
	void en_el_fondo_de_499_niveles_el_camino_tiene_tope_y_cuesta_como_el_nul() {
		String nombre = "n".repeat(40);
		String roto = anidado(nombre, "\\ud83d");
		String conNul = anidado(nombre, "\\u0000");

		assertThatThrownBy(() -> json.readTree(roto)).satisfies(error -> assertThat(rootLoneSurrogate(error).field())
				.isEqualTo(String.join(".", nombre, nombre, nombre, nombre)));
		rechazar(conNul, 50);
		rechazar(roto, 50);
		long nul = rechazar(conNul, 200);
		long surrogate = rechazar(roto, 200);

		assertThat(surrogate).isLessThan(3 * nul + 1_000_000_000L);
	}

	private static String anidado(String nombre, String valor) {
		return ("{\"" + nombre + "\":").repeat(499) + "\"" + valor + "\"" + "}".repeat(499);
	}

	/** Cuántos nanosegundos lleva rechazar ese cuerpo esa cantidad de veces. */
	private long rechazar(String cuerpo, int veces) {
		long desde = System.nanoTime();
		for (int i = 0; i < veces; i++) {
			assertThatThrownBy(() -> json.readTree(cuerpo)).isInstanceOf(StreamReadException.class);
		}
		return System.nanoTime() - desde;
	}

	@Test
	void los_emojis_enteros_y_otros_alfabetos_se_leen_igual() {
		String texto = "😀 👨‍👩‍👧 🇦🇷 漢字 العربية 𝐀";

		assertThat(json.readTree(("[\"" + texto + "\",\"\\ud83d\\ude00\"]").getBytes(StandardCharsets.UTF_8))
				.values()).extracting(JsonNode::asString).containsExactly(texto, "😀");
	}

	@Test
	void el_lector_que_admite_el_nul_tambien_admite_el_medio_emoji() {
		JsonNode leido = json.readerFor(JsonNode.class).withAttribute(NulText.ALLOWED, true)
				.readValue("{\"stdout\":\"\\ud83d\"}");

		assertThat(leido.get("stdout").asString()).isEqualTo("\ud83d");
	}

	private static LoneSurrogate rootLoneSurrogate(Throwable error) {
		for (Throwable cause = error; cause != null; cause = cause.getCause()) {
			if (cause instanceof LoneSurrogate found) {
				return found;
			}
		}
		throw new AssertionError("No es un surrogate suelto", error);
	}
}
