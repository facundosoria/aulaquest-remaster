package com.aulaquest.platform.infrastructure.security;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Las direcciones son de los rangos reservados para documentación y redes privadas.
class ClientKeyTest {

	private final ClientKey sinProxies = new ClientKey(List.of());
	private final ClientKey conProxies = new ClientKey(List.of("10.0.0.0/8", "192.0.2.7", "2001:db8:ffff::/48"));

	@Test
	void sin_proxies_configurados_no_se_cree_ningun_encabezado() {
		assertThat(sinProxies.of("10.0.0.1", List.of("198.51.100.1"))).isEqualTo("10.0.0.1");
	}

	@Test
	void un_encabezado_de_quien_no_es_proxy_de_confianza_no_se_cree() {
		assertThat(conProxies.of("198.51.100.9", List.of("198.51.100.1"))).isEqualTo("198.51.100.9");
		// Un proxy escrito como IP suelta es esa dirección y no un patrón.
		assertThat(conProxies.of("192.0.2.70", List.of("198.51.100.1"))).isEqualTo("192.0.2.70");
	}

	@Test
	void se_toma_la_primera_de_derecha_a_izquierda_que_no_es_un_proxy() {
		// La de más a la izquierda la inventó el cliente; las dos de la derecha son proxies propios.
		assertThat(conProxies.of("10.0.0.1", List.of("203.0.113.66, 198.51.100.1", "192.0.2.7,10.9.9.9")))
				.isEqualTo("198.51.100.1");
		assertThat(conProxies.of("2001:db8:ffff::1", List.of("198.51.100.1"))).isEqualTo("198.51.100.1");
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "unknown", "example.com", "198.51.100.1:443", "[2001:db8::1]", "999.1.1.1", "1.2.3",
			"fe80::1%eth0", "cafe:", "١.١.١.١"})
	void lo_que_no_es_una_direccion_corta_la_lectura(String basura) {
		assertThat(conProxies.of("10.0.0.1", List.of("203.0.113.66, " + basura + ", 10.0.0.2"))).isEqualTo("10.0.0.2");
	}

	@Test
	void ipv6_se_agrupa_por_64() {
		assertThat(sinProxies.of("2001:db8:1:2:aaaa::1", List.of()))
				.isEqualTo(sinProxies.of("2001:db8:1:2:ffff:ffff:ffff:ffff", List.of()))
				.isNotEqualTo(sinProxies.of("2001:db8:1:3::1", List.of()));
		assertThat(conProxies.of("10.0.0.1", List.of("2001:db8:1:2::5"))).endsWith("/64");
		// Una IPv4 escrita como IPv6 es esa IPv4: no caen todas en el mismo /64.
		assertThat(sinProxies.of("::ffff:198.51.100.1", List.of())).isEqualTo("198.51.100.1");
	}

	@Test
	void un_proxy_mal_escrito_no_deja_arrancar() {
		assertThatThrownBy(() -> new ClientKey(List.of("10.0.0.0/33"))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new ClientKey(List.of("proxy.local"))).isInstanceOf(IllegalArgumentException.class);
	}
}
