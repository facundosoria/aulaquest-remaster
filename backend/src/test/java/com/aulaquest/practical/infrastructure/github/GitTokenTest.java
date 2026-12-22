package com.aulaquest.practical.infrastructure.github;

import java.io.NotSerializableException;
import java.io.ObjectOutputStream;
import java.io.OutputStream;
import java.util.Map;

import com.aulaquest.practical.domain.port.GitHostException;
import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import com.fasterxml.jackson.annotation.PropertyAccessor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Un secreto no se ve por ningún camino que no sea {@code reveal()} (criterio 31). */
class GitTokenTest {

	private static final String VALOR = "ghs_valorDePrueba";

	private record ConUnToken(String nombre, GitToken token) {
	}

	@Test
	void ni_su_texto_ni_el_de_quien_lo_tiene_lo_muestran() {
		GitToken token = GitToken.of(VALOR);

		assertThat(token).hasToString("[oculto]");
		assertThat("Bearer " + token + String.format("%s", token) + new ConUnToken("x", token) + Map.of("t", token))
				.doesNotContain(VALOR);
	}

	@Test
	void ni_su_json_aunque_quien_lo_arma_lea_los_campos_privados() {
		JsonMapper leeTodo = JsonMapper.builder()
				.changeDefaultVisibility(visibility -> visibility.withVisibility(PropertyAccessor.ALL, Visibility.ANY))
				.build();

		assertThat(leeTodo.writeValueAsString(new ConUnToken("x", GitToken.of(VALOR))))
				.isEqualTo("{\"nombre\":\"x\",\"token\":\"[oculto]\"}");
		assertThat(JsonMapper.shared().writeValueAsString(new GitSecret(VALOR))).isEqualTo("\"[oculto]\"");
	}

	@Test
	void no_se_puede_serializar() {
		assertThatThrownBy(() -> new ObjectOutputStream(OutputStream.nullOutputStream()).writeObject(GitToken.of(VALOR)))
				.isInstanceOf(NotSerializableException.class);
	}

	/** El cliente HTTP los rechazaría con un error que muestra el encabezado entero. */
	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {VALOR + "\n", VALOR + "\r\nX-Otro: 1", VALOR + " ", VALOR + "ñ", VALOR + "\u0000"})
	void lo_que_no_entra_en_un_encabezado_no_es_un_token_y_el_error_no_lo_muestra(String raro) {
		assertThatThrownBy(() -> GitToken.of(raro)).isInstanceOf(GitHostException.class)
				.hasNoCause().hasMessageNotContaining(VALOR);
	}

	@Test
	void tiene_un_largo_maximo() {
		assertThat(GitToken.of("a".repeat(GitToken.MAX_LENGTH)).reveal()).hasSize(GitToken.MAX_LENGTH);
		assertThatThrownBy(() -> GitToken.of("a".repeat(GitToken.MAX_LENGTH + 1))).isInstanceOf(GitHostException.class);
	}
}
