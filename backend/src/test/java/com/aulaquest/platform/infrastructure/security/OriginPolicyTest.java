package com.aulaquest.platform.infrastructure.security;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class OriginPolicyTest {

	private final OriginPolicy policy = new OriginPolicy(List.of("https://app.aulaquest.test/"));

	@ParameterizedTest
	@ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
	void un_pedido_que_modifica_desde_otro_sitio_se_rechaza(String method) {
		assertThat(policy.allows(method, "https://sitio-ajeno.test")).isFalse();
	}

	@Test
	void el_origen_del_front_pasa_sin_importar_mayusculas_ni_la_barra_final() {
		assertThat(policy.allows("POST", "https://APP.aulaquest.test")).isTrue();
	}

	@Test
	void un_origen_parecido_no_es_el_del_front() {
		assertThat(policy.allows("POST", "https://app.aulaquest.test.sitio-ajeno.test")).isFalse();
		assertThat(policy.allows("POST", "http://app.aulaquest.test")).isFalse();
	}

	/** Lo manda un iframe aislado o una redirección entre sitios: no es el front. */
	@Test
	void el_origen_null_se_rechaza() {
		assertThat(policy.allows("POST", "null")).isFalse();
	}

	@Test
	void sin_origin_no_es_un_navegador_y_pasa() {
		assertThat(policy.allows("POST", null)).isTrue();
	}

	@Test
	void leer_no_se_frena() {
		assertThat(policy.allows("GET", "https://sitio-ajeno.test")).isTrue();
	}
}
