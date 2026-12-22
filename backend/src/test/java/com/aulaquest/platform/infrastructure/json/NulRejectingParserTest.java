package com.aulaquest.platform.infrastructure.json;

import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import com.aulaquest.platform.spi.json.NulText;
import org.junit.jupiter.api.Test;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * El rechazo vale por cualquier camino por el que Jackson avance: un record (que lee por nombres), un mapa, una
 * lista, un árbol, un campo que se saltea, y cualquier origen. No guarda el cuerpo: mira token por token.
 */
class NulRejectingParserTest {

	private static final String NUL = "\\u0000";

	private record Sonda(String name, int n, List<String> tags, Map<String, Object> extra, JsonNode tree) {
	}

	/** Con campos, Jackson avanza por otros métodos que con un record: compara nombres y saltea lo que no conoce. */
	static class SondaConCampos {
		public String name;
		public int n;
	}

	private final JsonMapper json = JsonMapper
			.builder(new NulRejectingJsonFactory(JsonFactory.builder()))
			.build();

	@Test
	void sin_el_caracter_se_lee_igual_que_siempre() {
		Sonda leida = json.readValue("""
				{"name":"a","n":1,"tags":["b"],"desconocido":{"x":[1,{"y":"z"}]},"extra":{"k":["v"]},"tree":{"t":true}}""",
				Sonda.class);

		assertThat(leida.name()).isEqualTo("a");
		assertThat(leida.n()).isEqualTo(1);
		assertThat(leida.tags()).containsExactly("b");
		assertThat(leida.extra()).containsEntry("k", List.of("v"));
		assertThat(leida.tree().get("t").asBoolean()).isTrue();
	}

	@Test
	void el_caracter_se_rechaza_en_cualquier_lugar() {
		for (String cuerpo : List.of(
				"{\"name\":\"" + NUL + "\"}",
				"{\"name" + NUL + "\":1}",
				"{\"tags\":[\"a\",\"" + NUL + "\"]}",
				"{\"extra\":{\"k\":{\"j\":[\"" + NUL + "\"]}}}",
				"{\"extra\":{\"" + NUL + "\":1}}",
				"{\"tree\":[{\"a\":\"" + NUL + "\"}]}",
				"{\"desconocido\":{\"a\":[\"" + NUL + "\"]}}",
				"{\"name\":\"a\",\"desconocido\":\"" + NUL + "\"}")) {
			assertThatThrownBy(() -> json.readValue(cuerpo, Sonda.class)).as(cuerpo).hasMessageContaining("U+0000");
		}
	}

	@Test
	void tambien_en_los_nombres_y_en_lo_que_se_saltea_de_una_clase_con_campos() {
		JsonMapper tolerante = json.rebuild().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

		assertThat(tolerante.readValue("{\"desconocido\":{\"a\":[{\"b\":1}]},\"n\":2}", SondaConCampos.class).n)
				.isEqualTo(2);
		for (String cuerpo : List.of(
				"{\"name" + NUL + "\":1}",
				"{\"n\":1,\"otro" + NUL + "\":1}",
				"{\"desconocido\":{\"a\":[\"" + NUL + "\"]}}",
				"{\"desconocido\":[{\"a" + NUL + "\":1}]}")) {
			assertThatThrownBy(() -> tolerante.readValue(cuerpo, SondaConCampos.class)).as(cuerpo)
					.hasMessageContaining("U+0000");
		}
	}

	@Test
	void de_bytes_de_un_flujo_o_de_caracteres_es_lo_mismo() {
		String cuerpo = "{\"name\":\"" + NUL + "\"}";
		byte[] bytes = cuerpo.getBytes(StandardCharsets.UTF_8);

		assertThatThrownBy(() -> json.readValue(bytes, Sonda.class)).hasMessageContaining("U+0000");
		assertThatThrownBy(() -> json.readValue(new ByteArrayInputStream(bytes), Sonda.class))
				.hasMessageContaining("U+0000");
		assertThatThrownBy(() -> json.readValue(new InputStreamReader(new ByteArrayInputStream(bytes),
				StandardCharsets.ISO_8859_1), Sonda.class)).hasMessageContaining("U+0000");
		assertThatThrownBy(() -> json.readValue(cuerpo, Sonda.class)).hasMessageContaining("U+0000");
	}

	@Test
	void quien_lo_limpia_despues_lo_puede_leer() {
		Sonda leida = json.readerFor(Sonda.class).withAttribute(NulText.ALLOWED, true)
				.readValue("{\"name\":\"a" + NUL + "b\",\"n\":1}");

		assertThat(leida.name()).isEqualTo("a\0b");
	}
}
