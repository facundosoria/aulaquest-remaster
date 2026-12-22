package com.aulaquest.ai.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import com.aulaquest.ai.infrastructure.provider.NoProvider;
import com.aulaquest.ai.infrastructure.provider.OpenAiCompatibleProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

/** La clave de estos tests es inventada. */
class AiPropertiesTest {

	private static final String CANARIO = "falsa-aaaa-bbbb";

	private static final Map<String, String> COMPLETE = Map.of("provider", "openai-compatible", "base-url",
			"https://modelos.example/openai/v1", "model", "modelo-inventado", "api-key", CANARIO, "usd-per-1k-tokens",
			"0.0006");

	private static AiProperties bind(Map<String, String> values) {
		StandardEnvironment environment = new StandardEnvironment();
		environment.getPropertySources().forEach(source -> environment.getPropertySources().remove(source.getName()));
		Map<String, Object> prefixed = new HashMap<>();
		values.forEach((name, value) -> prefixed.put("aulaquest.ai." + name, value));
		environment.getPropertySources().addFirst(new MapPropertySource("test", prefixed));
		return new Binder(ConfigurationPropertySources.get(environment))
				.bindOrCreate("aulaquest.ai", AiProperties.class);
	}

	private static Map<String, String> with(String name, String value) {
		Map<String, String> values = new HashMap<>(COMPLETE);
		values.put(name, value);
		return values;
	}

	@Test
	void sin_configurar_no_hay_proveedor_y_valen_los_valores_de_la_spec() {
		AiProperties properties = bind(Map.of());

		assertThat(properties.provider()).isEqualTo("none");
		assertThat(properties.maxOutputTokens()).isEqualTo(512);
		assertThat(properties.tutorTimeout()).isEqualTo(Duration.ofSeconds(6));
		assertThat(properties.retry()).isEqualTo(new AiProperties.Retry(3, Duration.ofMillis(200)));
		assertThat(properties.breaker()).isEqualTo(new AiProperties.Breaker(5, 50, Duration.ofSeconds(30)));
		assertThat(properties.ceilings())
				.isEqualTo(new AiProperties.Ceilings(20_000, 20_000_000, new BigDecimal("50"), 200, 100));
		assertThat(new AiConfig().aiModelProvider(properties, new MockEnvironment())).isInstanceOf(NoProvider.class);
	}

	/** El {@code application.yml} que se despliega, sin variables de entorno. */
	@Test
	void el_application_yml_viene_apagado_y_sin_ningun_dato_de_un_proveedor() throws IOException {
		StandardEnvironment environment = new StandardEnvironment();
		environment.getPropertySources().forEach(source -> environment.getPropertySources().remove(source.getName()));
		new YamlPropertySourceLoader().load("yml", new ClassPathResource("application.yml"))
				.forEach(environment.getPropertySources()::addLast);
		ConfigurationPropertySources.attach(environment);
		AiProperties properties = Binder.get(environment).bindOrCreate("aulaquest.ai", AiProperties.class);

		assertThat(properties.provider()).isEqualTo("none");
		assertThat(properties.baseUrl()).isNull();
		assertThat(properties.model()).isNull();
		assertThat(properties.apiKey()).isNull();
		assertThat(properties.usdPer1kTokens()).isNull();
	}

	@Test
	void completo_arma_el_adaptador_y_no_muestra_la_clave() {
		AiProperties properties = bind(COMPLETE);

		assertThat(new AiConfig().aiModelProvider(properties, new MockEnvironment()))
				.isInstanceOf(OpenAiCompatibleProvider.class);
		assertThat(properties.toString()).doesNotContain(CANARIO).contains("apiKey=configurada");
	}

	@Test
	void el_proveedor_de_prueba_fuera_de_los_tests_no_llama_a_nadie() {
		assertThat(new AiConfig().aiModelProvider(bind(with("provider", "scripted")), new MockEnvironment()))
				.isInstanceOf(NoProvider.class);
	}

	@ParameterizedTest
	@ValueSource(strings = { "base-url", "model", "api-key", "usd-per-1k-tokens" })
	void al_que_le_falta_algo_no_arranca(String missing) {
		assertThatThrownBy(() -> bind(with(missing, ""))).hasStackTraceContaining(missing.equals("api-key")
				? "AULAQUEST_AI_API_KEY" : missing);
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"http://modelos.example/v1", "ftp://localhost/v1", "modelos.example/v1", "https:/v1", "https://",
			"http://localhost.example/v1", "http://localhost@modelos.example/v1", "http://127.0.0.1.example/v1",
			"https://usuario:secreto@modelos.example/v1", "https://modelos.example/v1?key=a",
			"https://modelos.example/v1#a", "https://con espacio/v1",
	})
	void una_direccion_que_no_es_segura_no_arranca_y_no_se_repite_en_el_error(String url) {
		assertThatThrownBy(() -> bind(with("base-url", url))).hasStackTraceContaining("base-url")
				.satisfies(error -> assertThat(trace(error)).doesNotContain("secreto").doesNotContain(CANARIO));
	}

	@ParameterizedTest
	@ValueSource(strings = { "http://localhost:1234/v1", "http://127.0.0.1/v1", "http://[::1]:9/v1" })
	void http_a_la_propia_maquina_solo_en_local_y_en_tests(String url) {
		AiProperties properties = bind(with("base-url", url));
		MockEnvironment production = new MockEnvironment();
		production.setActiveProfiles("prod");

		assertThatIllegalStateException().isThrownBy(() -> new AiConfig().aiModelProvider(properties, production));
		for (String profile : new String[] { "local", "test" }) {
			MockEnvironment development = new MockEnvironment();
			development.setActiveProfiles(profile);
			assertThat(new AiConfig().aiModelProvider(properties, development))
					.isInstanceOf(OpenAiCompatibleProvider.class);
		}
	}

	@ParameterizedTest
	@ValueSource(strings = { "con espacio", "con\nsalto", "con\u0000nulo", "con-ñ" })
	void una_clave_con_caracteres_raros_no_arranca_y_no_se_repite_en_el_error(String ending) {
		String key = CANARIO + ending + "x";

		assertThatThrownBy(() -> bind(with("api-key", key))).hasStackTraceContaining("api-key")
				.satisfies(error -> assertThat(trace(error)).doesNotContain(CANARIO));
	}

	@ParameterizedTest
	@CsvSource({ "usd-per-1k-tokens,0", "usd-per-1k-tokens,-1", "max-output-tokens,513", "max-output-tokens,0",
			"tutor-timeout,PT0S", "retry.max-attempts,0", "breaker.failure-rate,101", "ceilings.org-daily-calls,-1",
			"provider,groq" })
	void un_valor_fuera_de_rango_no_arranca(String name, String value) {
		assertThatThrownBy(() -> bind(with(name, value))).isInstanceOf(Exception.class);
	}

	@Test
	void una_clave_con_un_salto_al_final_se_recorta() {
		assertThat(bind(with("api-key", CANARIO + "\n")).apiKey()).isEqualTo(CANARIO);
		assertThatIllegalArgumentException().isThrownBy(() -> new AiProperties("openai-compatible", null, null, null,
				null, 512, Duration.ofSeconds(6), null, null, null));
	}

	private static String trace(Throwable error) {
		var out = new java.io.StringWriter();
		error.printStackTrace(new java.io.PrintWriter(out));
		return out.toString();
	}
}
