package com.aulaquest.ai;

import static com.aulaquest.ai.Puerta.pedir;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.aulaquest.ai.application.Gateway;
import com.aulaquest.ai.domain.port.OrgSettings;
import com.aulaquest.ai.domain.port.AiInstallation;
import com.aulaquest.ai.domain.port.ModelAnswer;
import com.aulaquest.ai.domain.port.ModelPrompt;
import com.aulaquest.ai.domain.port.ProviderFailure;
import com.aulaquest.ai.domain.port.QuotaCounters;
import com.aulaquest.ai.domain.port.UsageRecords;
import com.aulaquest.ai.domain.rules.FailureKind;
import com.aulaquest.ai.infrastructure.provider.OpenAiCompatibleProvider;
import com.aulaquest.ai.spi.AiProblem;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.ScriptedModelProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/** Criterios 12 a 14: plazo, reintentos y cortacircuitos, y lo que queda anotado y gastado de cada falla. */
@IntegrationTest
class ResilienciaIT {

	private static final String START = "2026-12-22T10:00:00Z";

	private final Puerta puerta;
	private final AiInstallation installation;
	private final JdbcTemplate jdbc;
	private final ScriptedModelProvider provider = new ScriptedModelProvider();
	private final Puerta.Reloj reloj = new Puerta.Reloj(START);
	private final UUID organization;
	private final UUID account = UUID.randomUUID();

	@Autowired
	ResilienciaIT(OrgSettings settings, QuotaCounters counters, UsageRecords usage,
			PlatformTransactionManager transactions, JdbcTemplate jdbc, AiInstallation installation) {
		this.installation = installation;
		this.puerta = new Puerta(settings, counters, usage, transactions);
		this.organization = puerta.organizacion();
		this.jdbc = jdbc;
	}

	/** El plazo es el de fábrica, 6 s: se mide de verdad. */
	@Test
	void un_proveedor_mas_lento_que_el_plazo_es_503_a_tiempo_sin_gastar_el_cupo_del_alumno() {
		Gateway gateway = puerta.con(provider, reloj);
		provider.answerAfter(Duration.ofSeconds(30), ScriptedModelProvider.DEFAULT);

		long start = System.nanoTime();
		rechaza(gateway, AiProblem.AI_UNAVAILABLE);
		Duration took = Duration.ofNanos(System.nanoTime() - start);

		assertThat(took).isBetween(Duration.ofSeconds(6), Duration.ofSeconds(8));
		System.out.println("Criterio 12: respondió en " + took.toMillis() + " ms con plazo de 6000 ms");
		assertThat(consumo()).singleElement().satisfies(row -> assertThat(row).containsEntry("outcome", "FAILED")
				.containsEntry("failure", "TIMEOUT").containsEntry("attempts", 1));
		assertThat(contador("USER")).containsEntry("calls", 0).containsEntry("reserved_calls", 0)
				.containsEntry("tokens", 0L).containsEntry("reserved_tokens", 0L);
		// El proveedor pudo haberlo cobrado: a la organización se le anota la reserva.
		assertThat(contador("ORG")).containsEntry("calls", 1).containsEntry("reserved_calls", 0);
		assertThat((Long) contador("ORG").get("tokens")).isGreaterThan(512);
	}

	@Test
	void un_500_se_reintenta_y_un_400_no() {
		Gateway gateway = puerta.con(provider, reloj);
		provider.fail(FailureKind.HTTP_5XX);

		assertThat(pedir(gateway, organization, account).text()).isEqualTo("Respuesta de prueba.");
		assertThat(provider.prompts()).hasSize(2);

		provider.reset();
		provider.fail(FailureKind.HTTP_4XX);
		rechaza(gateway, AiProblem.AI_UNAVAILABLE);
		assertThat(provider.prompts()).hasSize(1);

		assertThat(consumo()).extracting(row -> row.get("outcome") + " " + row.get("attempts"))
				.containsExactly("OK 2", "FAILED 1");
		assertThat(contador("ORG")).containsEntry("calls", 1).containsEntry("reserved_calls", 0);
		assertThat(contador("USER")).containsEntry("calls", 1).containsEntry("reserved_calls", 0);
	}

	@Test
	void con_tres_fallas_en_cinco_se_abre_y_a_los_30_segundos_deja_pasar_una() {
		Gateway gateway = puerta.con(provider, reloj);
		pedir(gateway, organization, account);
		pedir(gateway, organization, account);
		for (int i = 0; i < 3; i++) {
			provider.fail(FailureKind.HTTP_4XX);
			rechaza(gateway, AiProblem.AI_UNAVAILABLE);
		}
		assertThat(provider.prompts()).hasSize(5);

		rechaza(gateway, AiProblem.AI_UNAVAILABLE);
		reloj.advance(Duration.ofSeconds(29));
		rechaza(gateway, AiProblem.AI_UNAVAILABLE);
		assertThat(provider.prompts()).hasSize(5);
		// Lo rechazado sin llamar no deja filas.
		assertThat(consumo()).hasSize(5);
		assertThat(contador("ORG")).containsEntry("calls", 2).containsEntry("reserved_calls", 0);

		reloj.advance(Duration.ofSeconds(1));
		pedir(gateway, organization, account);
		pedir(gateway, organization, account);
		assertThat(provider.prompts()).hasSize(7);
	}

	/** Los tokens que dice el proveedor no se creen enteros. */
	@Test
	void los_tokens_que_informa_el_proveedor_se_acotan() {
		Gateway gateway = puerta.con(provider, reloj);
		provider.answer(new ModelAnswer("Probá con un bucle.", Integer.MAX_VALUE, Integer.MAX_VALUE));
		provider.answer(new ModelAnswer("Probá con un bucle.", null, 0));

		var inflated = pedir(gateway, organization, account);
		var silent = pedir(gateway, organization, account);

		// La entrada, a los bytes de lo mandado; la salida, a la máxima pedida.
		assertThat(inflated.inputTokens()).isBetween(silent.inputTokens(), 2_000);
		assertThat(inflated.outputTokens()).isEqualTo(512);
		// Sin informar (o en cero) vale la estimación.
		assertThat(silent.outputTokens()).isEqualTo(512);
		assertThat(contador("ORG")).containsEntry("tokens",
				(long) inflated.inputTokens() + silent.inputTokens() + 1_024);
	}

	/** Una respuesta que queda vacía ya se cobró: la paga la organización con lo informado, no el alumno. */
	@Test
	void una_respuesta_vacia_la_paga_la_organizacion_y_no_el_alumno() {
		Gateway gateway = puerta.con(provider, reloj);
		provider.answer(new ModelAnswer("\u200B\u202E", 100, 20));

		rechaza(gateway, AiProblem.AI_UNAVAILABLE);

		assertThat(contador("ORG")).containsEntry("calls", 1).containsEntry("tokens", 120L);
		assertThat(contador("USER")).containsEntry("calls", 0).containsEntry("reserved_tokens", 0L);
		assertThat(consumo()).singleElement().satisfies(row -> assertThat(row).containsEntry("failure", "EMPTY_REPLY")
				.containsEntry("input_tokens", 100).containsEntry("output_tokens", 20));
	}

	/** Si el modelo se niega a contestar no hay texto: es una respuesta vacía, no una que no se entiende. */
	@Test
	void una_respuesta_sin_texto_cuenta_como_vacia() {
		Gateway gateway = puerta.con(provider, reloj);
		provider.answer(new ModelAnswer(null, 100, 20));

		rechaza(gateway, AiProblem.AI_UNAVAILABLE);

		assertThat(contador("ORG")).containsEntry("tokens", 120L);
		assertThat(consumo()).singleElement().satisfies(row -> assertThat(row).containsEntry("failure", "EMPTY_REPLY"));
	}

	/** Como si la aplicación se cayera en medio de la llamada: la reserva queda y cuenta contra el tope. */
	@Test
	void si_no_se_llega_a_ajustar_la_reserva_queda_hasta_el_dia_siguiente() {
		Gateway gateway = puerta.con(new ScriptedModelProvider() {
			@Override
			public ModelAnswer complete(ModelPrompt prompt, Duration timeout) {
				throw new AssertionError("caída inventada");
			}
		}, reloj);

		assertThatThrownBy(() -> pedir(gateway, organization, account)).isInstanceOf(AssertionError.class);

		assertThat(contador("ORG")).containsEntry("calls", 0).containsEntry("reserved_calls", 1);
		assertThat(contador("USER")).containsEntry("reserved_calls", 1);
		assertThat(consumo()).isEmpty();
	}

	/** Lo que provoca un pedido (400 o una respuesta vacía) no le corta la IA a los demás. */
	@Test
	void un_pedido_rechazado_o_una_respuesta_vacia_no_abren_el_cortacircuitos() {
		Gateway gateway = puerta.con(provider, reloj);
		for (int i = 0; i < 12; i++) {
			if (i % 2 == 0) {
				provider.fail(FailureKind.HTTP_REJECTED);
			} else {
				provider.answer(new ModelAnswer("\u200B", 10, 1));
			}
			rechazaA(gateway, UUID.randomUUID());
		}

		pedir(gateway, organization, account);

		assertThat(provider.prompts()).hasSize(13);
		// Un rechazo no se reintenta ni se cobra.
		assertThat(contador("ORG")).containsEntry("calls", 7);
	}

	/** La de prueba que termina en neutro no cierra ni vuelve a abrir: la siguiente es otra prueba. */
	@Test
	void una_prueba_que_termina_en_neutro_deja_lugar_para_otra() {
		Gateway gateway = puerta.con(provider, reloj);
		abrir(gateway);
		reloj.advance(Duration.ofSeconds(30));
		provider.fail(FailureKind.HTTP_REJECTED);
		rechazaA(gateway, UUID.randomUUID());

		provider.fail(FailureKind.HTTP_4XX);
		rechazaA(gateway, UUID.randomUUID());
		assertThat(provider.prompts()).hasSize(7);
		// Seguía a prueba: esa falla lo volvió a abrir. Con el circuito cerrado, una sola no alcanzaba.
		rechazaA(gateway, UUID.randomUUID());
		assertThat(provider.prompts()).hasSize(7);
	}

	/** Una respuesta que no se entiende sí es del proveedor: cuenta para el cortacircuitos y se cobra. */
	@Test
	void una_respuesta_inservible_se_cobra_y_cuenta_para_el_cortacircuitos() {
		Gateway gateway = puerta.con(provider, reloj);
		pedir(gateway, organization, account);
		pedir(gateway, organization, account);
		long before = (Long) contador("ORG").get("tokens");
		for (int i = 0; i < 3; i++) {
			provider.fail(FailureKind.INVALID_REPLY);
			rechazaA(gateway, UUID.randomUUID());
		}

		rechazaA(gateway, UUID.randomUUID());

		assertThat(provider.prompts()).hasSize(5);
		assertThat(contador("ORG")).containsEntry("calls", 5).containsEntry("reserved_calls", 0);
		assertThat((Long) contador("ORG").get("tokens") - before).isGreaterThan(3 * 512);
	}

	/** Un 200 cortado ya se pudo cobrar: se anota como respuesta inservible y no se vuelve a pedir. */
	@Test
	void un_200_con_el_cuerpo_cortado_se_cobra_y_no_se_reintenta() throws Exception {
		AtomicInteger calls = new AtomicInteger();
		try (ServerSocket server = new ServerSocket(0, 10, InetAddress.getLoopbackAddress())) {
			Thread.ofVirtual().start(() -> cortar(server, calls));
			Gateway gateway = puerta.con(new OpenAiCompatibleProvider(
					URI.create("http://127.0.0.1:" + server.getLocalPort()), "modelo-inventado", "falsa-cccc"), reloj);

			rechaza(gateway, AiProblem.AI_UNAVAILABLE);
		}

		assertThat(calls).hasValue(1);
		assertThat(contador("ORG")).containsEntry("calls", 1);
		assertThat(consumo()).singleElement().satisfies(row -> assertThat(row).containsEntry("failure", "INVALID_REPLY")
				.containsEntry("attempts", 1));
	}

	/** Promete 500 bytes, manda uno y corta. */
	private static void cortar(ServerSocket server, AtomicInteger calls) {
		while (!server.isClosed()) {
			try (Socket client = server.accept()) {
				calls.incrementAndGet();
				BufferedReader in = new BufferedReader(
						new InputStreamReader(client.getInputStream(), StandardCharsets.ISO_8859_1));
				int length = 0;
				for (String line = in.readLine(); line != null && !line.isEmpty(); line = in.readLine()) {
					if (line.toLowerCase(Locale.ROOT).startsWith("content-length:")) {
						length = Integer.parseInt(line.substring(15).strip());
					}
				}
				for (int i = 0; i < length; i++) {
					in.read();
				}
				client.getOutputStream().write(
						"HTTP/1.1 200 OK\r\nContent-Length: 500\r\n\r\n{".getBytes(StandardCharsets.US_ASCII));
				client.getOutputStream().flush();
			} catch (IOException closed) {
				return;
			}
		}
	}

	@Test
	void el_plazo_es_uno_solo_para_todos_los_intentos() {
		List<Duration> timeouts = new ArrayList<>();
		Gateway gateway = puerta.con(new ScriptedModelProvider() {
			@Override
			public ModelAnswer complete(ModelPrompt prompt, Duration timeout) throws ProviderFailure {
				timeouts.add(timeout);
				if (timeouts.size() == 1) {
					try {
						Thread.sleep(300);
					} catch (InterruptedException e) {
						throw new IllegalStateException(e);
					}
					throw new ProviderFailure(FailureKind.HTTP_5XX);
				}
				return ScriptedModelProvider.DEFAULT;
			}
		}, reloj);

		pedir(gateway, organization, account);

		assertThat(timeouts).hasSize(2);
		assertThat(timeouts.get(1)).isLessThanOrEqualTo(timeouts.get(0).minusMillis(300));
	}

	/** La llamada cruza la medianoche: se ajusta y se anota en el día en que se reservó. */
	@Test
	void el_ajuste_y_el_consumo_van_al_dia_de_la_reserva() {
		Puerta.Reloj late = new Puerta.Reloj("2026-12-22T23:59:59Z");
		Gateway gateway = puerta.con(new ScriptedModelProvider() {
			@Override
			public ModelAnswer complete(ModelPrompt prompt, Duration timeout) {
				late.advance(Duration.ofSeconds(2));
				return ScriptedModelProvider.DEFAULT;
			}
		}, late);

		pedir(gateway, organization, account);

		assertThat(jdbc.queryForList("SELECT day::text || ' ' || calls || ' ' || reserved_calls FROM ai_quota_counter"
				+ " WHERE organization_id = ?", String.class, organization))
				.containsExactly("2026-12-22 1 0", "2026-12-22 1 0");
		assertThat(consumo()).singleElement()
				.satisfies(row -> assertThat(row.get("day")).hasToString("2026-12-22"));
	}

	@Test
	void los_frenos_de_fabrica() {
		assertThat(installation.maxConcurrentCalls()).isEqualTo(20);
		assertThat(installation.maxUserFailures()).isEqualTo(5);
		assertThat(installation.userFailureWindow()).isEqualTo(Duration.ofMinutes(10));
	}

	/** Dos que andan y tres fallas del proveedor: cinco llamadas, abierto. */
	private void abrir(Gateway gateway) {
		pedir(gateway, organization, account);
		pedir(gateway, organization, account);
		for (int i = 0; i < 3; i++) {
			provider.fail(FailureKind.HTTP_4XX);
			rechazaA(gateway, UUID.randomUUID());
		}
	}

	private void rechazaA(Gateway gateway, UUID student) {
		assertThatThrownBy(() -> pedir(gateway, organization, student)).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(AiProblem.AI_UNAVAILABLE));
	}

	private void rechaza(Gateway gateway, AiProblem problem) {
		assertThatThrownBy(() -> pedir(gateway, organization, account))
				.isInstanceOfSatisfying(ProblemException.class, e -> assertThat(e.type()).isEqualTo(problem));
	}

	private List<Map<String, Object>> consumo() {
		return jdbc.queryForList("SELECT * FROM ai_usage WHERE organization_id = ? ORDER BY created_at, ctid",
				organization);
	}

	private Map<String, Object> contador(String scope) {
		return jdbc.queryForMap("SELECT * FROM ai_quota_counter WHERE organization_id = ? AND scope = ?",
				organization, scope);
	}
}
