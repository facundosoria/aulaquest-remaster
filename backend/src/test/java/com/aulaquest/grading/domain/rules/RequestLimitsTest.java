package com.aulaquest.grading.domain.rules;

import java.util.UUID;

import com.aulaquest.grading.domain.rules.RequestLimits.CheckedRequest;
import com.aulaquest.grading.spi.GradingProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La parte pura del criterio 3: los topes de un pedido, en el borde. */
class RequestLimitsTest {

	private static final UUID ALUMNO = UUID.fromString("00000000-0000-0000-0000-00000000000a");
	private static final String PLAN = "{\"suites\":[{\"id\":\"basicos\",\"points\":10}]}";

	@Test
	void un_pedido_sin_tiempo_ni_memoria_usa_los_del_perfil() {
		CheckedRequest pedido = check("practical", "clave", GradingProfile.NODE22_VITEST, null, null, "a", "b", PLAN);

		assertThat(pedido.timeoutSeconds()).isEqualTo(60);
		assertThat(pedido.memoryMb()).isEqualTo(512);
		assertThat(pedido.hash()).hasSize(64);
	}

	@Test
	void la_referencia_llega_a_500_caracteres_en_hangul_y_no_a_501() {
		String hangul500 = "한".repeat(500);

		assertThat(check("practical", "k", GradingProfile.JAVA21_JUNIT, null, null, hangul500, hangul500, PLAN)
				.sourceRef()).isEqualTo(hangul500);
		invalido(() -> check("practical", "k", GradingProfile.JAVA21_JUNIT, null, null, hangul500 + "한", "b", PLAN));
		invalido(() -> check("practical", "k", GradingProfile.JAVA21_JUNIT, null, null, "a", hangul500 + "한", PLAN));
		// Un emoji son dos unidades de UTF-16 y un carácter para PostgreSQL.
		assertThat(check("practical", "k", GradingProfile.JAVA21_JUNIT, null, null, "😀".repeat(500), "b", PLAN))
				.isNotNull();
	}

	@Test
	void la_clave_llega_a_100_caracteres_en_hangul_y_no_a_101() {
		assertThat(check("practical", "한".repeat(100), GradingProfile.JAVA21_JUNIT, null, null, "a", "b", PLAN))
				.isNotNull();
		invalido(() -> check("practical", "한".repeat(101), GradingProfile.JAVA21_JUNIT, null, null, "a", "b", PLAN));
		invalido(() -> check("practical", "", GradingProfile.JAVA21_JUNIT, null, null, "a", "b", PLAN));
	}

	@ParameterizedTest
	@ValueSource(strings = {"con\u0000nul", "con\nsalto", "suelto\uD800", "\uDC00suelto"})
	void la_clave_y_las_referencias_no_llevan_control_ni_sustitutos_sueltos(String texto) {
		invalido(() -> check("practical", texto, GradingProfile.JAVA21_JUNIT, null, null, "a", "b", PLAN));
		invalido(() -> check("practical", "k", GradingProfile.JAVA21_JUNIT, null, null, texto, "b", PLAN));
		invalido(() -> check("practical", "k", GradingProfile.JAVA21_JUNIT, null, null, "a", texto, PLAN));
	}

	@ParameterizedTest
	@EnumSource(GradingProfile.class)
	void el_tiempo_y_la_memoria_van_del_minimo_al_maximo_del_perfil(GradingProfile perfil) {
		int maxT = perfil.maxTimeoutSeconds();
		int minT = perfil.minTimeoutSeconds();
		int maxM = perfil.maxMemoryMb();
		int minM = perfil.minMemoryMb();

		assertThat(check("practical", "k", perfil, maxT, maxM, "a", "b", PLAN).timeoutSeconds()).isEqualTo(maxT);
		assertThat(check("practical", "k", perfil, minT, minM, "a", "b", PLAN).memoryMb()).isEqualTo(minM);
		invalido(() -> check("practical", "k", perfil, maxT + 1, null, "a", "b", PLAN));
		invalido(() -> check("practical", "k", perfil, minT - 1, null, "a", "b", PLAN));
		invalido(() -> check("practical", "k", perfil, null, maxM + 1, "a", "b", PLAN));
		invalido(() -> check("practical", "k", perfil, null, minM - 1, "a", "b", PLAN));
	}

	@Test
	void los_perfiles_tienen_los_limites_del_viejo() {
		assertThat(GradingProfile.byKey("java21-junit")).contains(GradingProfile.JAVA21_JUNIT);
		assertThat(GradingProfile.JAVA21_JUNIT.maxTimeoutSeconds()).isEqualTo(120);
		assertThat(GradingProfile.JAVA21_SPRING.minTimeoutSeconds()).isEqualTo(40);
		assertThat(GradingProfile.JAVA21_SPRING.minMemoryMb()).isEqualTo(320);
		assertThat(GradingProfile.DOTNET10_MSTEST.cpus()).isEqualTo(1.0);
		assertThat(GradingProfile.DOTNET10_MSTEST.pids()).isEqualTo(128);
		assertThat(GradingProfile.NODE22_VITEST.pids()).isEqualTo(256);
		assertThat(GradingProfile.byKey("Java21-junit")).isEmpty();
		for (GradingProfile perfil : GradingProfile.values()) {
			assertThat(perfil.defaultTimeoutSeconds()).isBetween(perfil.minTimeoutSeconds(), perfil.maxTimeoutSeconds());
			assertThat(perfil.defaultMemoryMb()).isBetween(perfil.minMemoryMb(), perfil.maxMemoryMb());
		}
	}

	@Test
	void el_plan_de_corrida_llega_a_256_kib_y_no_a_un_byte_mas() {
		String justo = planDeBytes(RequestLimits.MAX_RUN_PLAN_BYTES);
		assertThat(justo.getBytes(java.nio.charset.StandardCharsets.UTF_8)).hasSize(RequestLimits.MAX_RUN_PLAN_BYTES);

		assertThat(check("practical", "k", GradingProfile.JAVA21_JUNIT, null, null, "a", "b", justo)).isNotNull();
		invalido(() -> check("practical", "k", GradingProfile.JAVA21_JUNIT, null, null, "a", "b",
				planDeBytes(RequestLimits.MAX_RUN_PLAN_BYTES + 1)));
	}

	@Test
	void el_plan_de_corrida_se_mide_en_bytes_y_no_en_caracteres() {
		// 100.000 sílabas hangul son 300.000 bytes en UTF-8: pasan el tope aunque sean menos caracteres.
		String hangul = "{\"x\":\"" + "한".repeat(100_000) + "\"}";
		assertThat(hangul.length()).isLessThan(RequestLimits.MAX_RUN_PLAN_BYTES);

		invalido(() -> check("practical", "k", GradingProfile.JAVA21_JUNIT, null, null, "a", "b", hangul));
	}

	@ParameterizedTest
	@ValueSource(strings = {"[]", "[{\"a\":1}]", "\"texto\"", "42", "null", "", "{", "{\"a\":1} {\"b\":2}",
			"{\"a\":1}x", "{\"a\":1,\"a\":2}", "{'a':1}", "{\"a\":\"\uD800\"}"})
	void el_plan_de_corrida_tiene_que_ser_un_objeto_json(String plan) {
		invalido(() -> check("practical", "k", GradingProfile.JAVA21_JUNIT, null, null, "a", "b", plan));
	}

	@Test
	void un_objeto_vacio_o_con_espacios_alrededor_es_un_plan() {
		assertThat(check("practical", "k", GradingProfile.JAVA21_JUNIT, null, null, "a", "b", "{}")).isNotNull();
		assertThat(check("practical", "k", GradingProfile.JAVA21_JUNIT, null, null, "a", "b", " \n{\"a\":[1,{}]}\n"))
				.isNotNull();
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "Practical", "pract1cal", "pr-actical", "abcdefghijklmnopqrstuvwxyzabcde"})
	void el_requester_son_de_1_a_30_minusculas(String requester) {
		invalido(() -> check(requester, "k", GradingProfile.JAVA21_JUNIT, null, null, "a", "b", PLAN));
	}

	@Test
	void sin_perfil_ni_plan_no_hay_pedido() {
		invalido(() -> check("practical", "k", null, null, null, "a", "b", PLAN));
		invalido(() -> check("practical", "k", GradingProfile.JAVA21_JUNIT, null, null, "a", "b", null));
		invalido(() -> check("practical", null, GradingProfile.JAVA21_JUNIT, null, null, "a", "b", PLAN));
	}

	@Test
	void el_hash_cambia_con_cualquier_dato_y_no_con_el_tiempo_por_defecto_escrito() {
		String base = check("practical", "k", GradingProfile.JAVA21_JUNIT, null, null, "a", "b", PLAN).hash();

		assertThat(check("practical", "k", GradingProfile.JAVA21_JUNIT, 120, 1024, "a", "b", PLAN).hash()).isEqualTo(base);
		assertThat(check("practical", "k", GradingProfile.JAVA21_JUNIT, 119, null, "a", "b", PLAN).hash()).isNotEqualTo(base);
		assertThat(check("practical", "k", GradingProfile.JAVA21_JUNIT, null, null, "a", "b", PLAN.replace("10", "11")).hash())
				.isNotEqualTo(base);
		assertThat(check("practical", "k", GradingProfile.JAVA21_JUNIT, null, null, "a", "b", " " + PLAN).hash())
				.isNotEqualTo(base);
		assertThat(RequestLimits.check("practical", "k", ALUMNO, GradingProfile.JAVA21_JUNIT, null, null, "a", "b", PLAN)
				.hash()).isNotEqualTo(base);
		// El largo va delante de cada campo: correr un carácter de una referencia a la otra cambia el hash.
		assertThat(check("practical", "k", GradingProfile.JAVA21_JUNIT, null, null, "ab", "c", PLAN).hash())
				.isNotEqualTo(check("practical", "k", GradingProfile.JAVA21_JUNIT, null, null, "a", "bc", PLAN).hash());
	}

	private static CheckedRequest check(String requester, String key, GradingProfile profile, Integer timeout,
			Integer memory, String source, String tests, String plan) {
		return RequestLimits.check(requester, key, null, profile, timeout, memory, source, tests, plan);
	}

	/** Un objeto JSON de exactamente {@code bytes} bytes en UTF-8. */
	private static String planDeBytes(int bytes) {
		String inicio = "{\"x\":\"";
		String fin = "\"}";
		return inicio + "a".repeat(bytes - inicio.length() - fin.length()) + fin;
	}

	private static void invalido(org.assertj.core.api.ThrowableAssert.ThrowingCallable pedido) {
		assertThatThrownBy(pedido).isInstanceOf(IllegalArgumentException.class);
	}
}
