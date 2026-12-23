package com.aulaquest.chat.infrastructure;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

/** Las claves de estos tests son inventadas. */
class AesGcmMessageSealTest {

	/** 32 bytes que no son texto, como los de una clave al azar. */
	private static final String UNA = clave((byte) 1);
	private static final String OTRA = clave((byte) 2);
	private static final String DE_TEXTO = Base64.getEncoder()
			.encodeToString("clave-de-prueba-escrita-a-mano!!".getBytes(StandardCharsets.UTF_8));

	private static String clave(byte relleno) {
		byte[] bytes = new byte[32];
		java.util.Arrays.fill(bytes, relleno);
		return Base64.getEncoder().encodeToString(bytes);
	}

	private final AesGcmMessageSeal sello = AesGcmMessageSeal.of("k1:" + UNA, "k1", false);

	@Test
	void cifra_y_descifra_y_el_mismo_texto_no_se_guarda_igual_dos_veces() {
		String primero = sello.seal("hola 😀", "fila");
		String segundo = sello.seal("hola 😀", "fila");

		assertThat(primero).startsWith("v1:k1:").doesNotContain("hola").isNotEqualTo(segundo);
		// El nonce, los primeros 12 bytes, es distinto cada vez.
		assertThat(primero.substring(6, 22)).isNotEqualTo(segundo.substring(6, 22));
		assertThat(sello.open(primero, "fila")).contains("hola 😀");
		assertThat(sello.open(segundo, "fila")).contains("hola 😀");
	}

	@Test
	void con_otro_contexto_o_tocado_no_se_abre() {
		String valor = sello.seal("un secreto", "fila-1");
		byte[] bytes = Base64.getDecoder().decode(valor.substring(6));
		bytes[14] ^= 1;

		assertThat(sello.open(valor, "fila-2")).isEmpty();
		assertThat(sello.open("v1:k1:" + Base64.getEncoder().encodeToString(bytes), "fila-1")).isEmpty();
		assertThat(sello.open(valor.substring(0, valor.length() - 4), "fila-1")).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "hola", "v1:k1:", "v1:k1:no es base64", "v1:k1:AAAA", "v2:k1:AAAA", "v1:otra:AAAA" })
	void lo_que_no_es_un_valor_cifrado_no_se_abre_ni_rompe(String valor) {
		assertThat(sello.open(valor, "fila")).isEmpty();
	}

	@Test
	void una_clave_nueva_escribe_y_la_anterior_sigue_leyendo_lo_suyo() {
		String viejo = sello.seal("de antes", "fila");
		AesGcmMessageSeal rotado = AesGcmMessageSeal.of("k1:" + UNA + ", k2:" + OTRA, "k2", false);

		assertThat(rotado.open(viejo, "fila")).contains("de antes");
		assertThat(rotado.seal("de ahora", "fila")).startsWith("v1:k2:");
		// Sacada la anterior, lo suyo no se lee.
		assertThat(AesGcmMessageSeal.of("k2:" + OTRA, "k2", false).open(viejo, "fila")).isEmpty();
	}

	@Test
	void el_mensaje_mas_largo_cifrado_con_el_id_mas_largo_mide_lo_que_la_columna() {
		String id = "k".repeat(32);
		String valor = AesGcmMessageSeal.of(id + ":" + UNA, id, false).seal("😀".repeat(2_000), "fila");

		assertThat(valor).hasSize(10_740);
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { "  ", "sin-dos-puntos", "k1:", "k1:no-es-base64!", "k1:Y29ydGE=", "con espacio:AAAA",
			"abcdefghij-abcdefghij-abcdefghij-:AAAA" })
	void sin_claves_o_con_una_mal_formada_no_arranca(String claves) {
		assertThatThrownBy(() -> AesGcmMessageSeal.of(claves, "k1", true)).isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("aulaquest.chat.encryption.keys").hasNoCause();
	}

	/** Base64 de bytes al azar, inventado: ningún tramo suyo aparece en un mensaje de error por casualidad. */
	private static final String CANARIO = "q7Xz9Kf3Wv8Rj2Ly6Hd4Tn0Pb5Gs1Mc+Zk7Qw3Jx8mE=";

	/** Lo que pasa al pegar mal una clave, con cada una de las maneras de estar mal. */
	static Stream<Arguments> clavesMalPegadas() {
		String cortada = CANARIO.substring(0, 40);
		return Stream.of(Arguments.of("k1:" + cortada, "k1"), Arguments.of("k1:" + CANARIO.substring(0, 43), "k1"),
				Arguments.of("k1:" + CANARIO + "AAAA", "k1"), Arguments.of("k1:" + CANARIO + "!", "k1"),
				Arguments.of(CANARIO, "k1"), Arguments.of("k 1:" + CANARIO, "k1"), Arguments.of(CANARIO + ":k1", "k1"),
				Arguments.of("k1:" + CANARIO + "," + "k1:" + CANARIO, "k1"), Arguments.of("k1:" + CANARIO, CANARIO),
				Arguments.of("k1:" + CANARIO + ",k2:" + cortada, "k1"));
	}

	@ParameterizedTest
	@MethodSource("clavesMalPegadas")
	void el_error_de_una_clave_invalida_no_muestra_el_valor_ni_en_parte(String claves, String activa) {
		Throwable error = catchThrowable(() -> AesGcmMessageSeal.of(claves, activa, false));

		assertThat(error).isInstanceOf(IllegalStateException.class);
		String todo = "";
		for (Throwable causa = error; causa != null; causa = causa.getCause()) {
			todo += causa;
		}
		for (int i = 0; i + 6 <= CANARIO.length(); i++) {
			assertThat(todo).doesNotContain(CANARIO.substring(i, i + 6));
		}
	}

	@Test
	void una_clave_de_ceros_no_arranca_ni_en_desarrollo() {
		assertThatThrownBy(() -> AesGcmMessageSeal.of("k1:" + clave((byte) 0), "k1", true))
				.hasMessageContaining("ceros");
	}

	/** Lo que alguien puede escribir a mano y da 32 bytes: con letras de fuera de ASCII o el salto de {@code echo}. */
	@ParameterizedTest
	@ValueSource(strings = { "una contraseña escrita a mano!!", "una-contraseña-con-salto-final\n",
			"clave-de-prueba-escrita-a-mano!!" })
	void una_contrasena_hecha_clave_no_vale_en_produccion(String contrasena) {
		byte[] bytes = contrasena.translateEscapes().getBytes(StandardCharsets.UTF_8);
		assertThat(bytes).hasSize(32);

		assertThatThrownBy(() -> AesGcmMessageSeal.of("k1:" + Base64.getEncoder().encodeToString(bytes), "k1", false))
				.hasMessageContaining("texto");
	}

	@ParameterizedTest
	@CsvSource({ "'', false", "prod, false", "Local, false", "'local,prod', false", "'prod,local', false",
			"'test,prod', false", "'local,otro', false", "local, true", "test, true", "'local,test', true" })
	void la_clave_de_desarrollo_solo_vale_si_todos_los_perfiles_son_local_o_test(String perfiles, boolean vale) {
		ChatEncryptionProperties propiedades = new ChatEncryptionProperties("dev:" + DE_TEXTO, "dev");
		MockEnvironment entorno = new MockEnvironment();
		if (!perfiles.isEmpty()) {
			entorno.setActiveProfiles(perfiles.split(","));
		}

		Throwable error = catchThrowable(() -> new ChatEncryptionConfig().chatMessageSeal(propiedades, entorno));

		assertThat(error == null).isEqualTo(vale);
	}

	@Test
	void un_id_repetido_o_una_activa_que_no_esta_no_arrancan_y_el_error_no_muestra_nada() {
		assertThatThrownBy(() -> AesGcmMessageSeal.of("k1:" + UNA + ",k1:" + OTRA, "k1", false))
				.hasMessageContaining("repite").message().doesNotContain(UNA, OTRA);
		// Alguien puso la clave donde iba el id: tampoco sale.
		assertThatThrownBy(() -> AesGcmMessageSeal.of("k1:" + UNA, OTRA, false))
				.hasMessageContaining("aulaquest.chat.encryption.active-key").message().doesNotContain(UNA, OTRA);
		assertThatThrownBy(() -> AesGcmMessageSeal.of("k1:" + UNA, null, false))
				.hasMessageContaining("active-key");
	}

	@Test
	void una_clave_de_texto_solo_vale_en_local_y_en_los_tests() {
		ChatEncryptionProperties propiedades = new ChatEncryptionProperties("dev:" + DE_TEXTO, "dev");
		MockEnvironment produccion = new MockEnvironment();
		MockEnvironment local = new MockEnvironment();
		local.setActiveProfiles("local");

		assertThatThrownBy(() -> new ChatEncryptionConfig().chatMessageSeal(propiedades, produccion))
				.hasMessageContaining("aulaquest.chat.encryption.keys").message().doesNotContain(DE_TEXTO);
		assertThat(new ChatEncryptionConfig().chatMessageSeal(propiedades, local).readsPlaintext()).isTrue();
		assertThat(sello.readsPlaintext()).isFalse();
		assertThat(propiedades.toString()).doesNotContain(DE_TEXTO);
	}
}
