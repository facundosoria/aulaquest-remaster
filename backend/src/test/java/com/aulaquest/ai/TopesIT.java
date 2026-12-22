package com.aulaquest.ai;

import static com.aulaquest.ai.Puerta.pedir;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.aulaquest.ai.application.Gateway;
import com.aulaquest.ai.application.InstructionCatalog;
import com.aulaquest.ai.domain.AiOrgSettings;
import com.aulaquest.ai.domain.port.ModelAnswer;
import com.aulaquest.ai.domain.port.OrgSettings;
import com.aulaquest.ai.domain.port.QuotaCounters;
import com.aulaquest.ai.domain.port.UsageRecords;
import com.aulaquest.ai.spi.AiActor;
import com.aulaquest.ai.spi.AiFunction;
import com.aulaquest.ai.spi.AiGateway;
import com.aulaquest.ai.spi.AiProblem;
import com.aulaquest.ai.spi.AiRequest;
import com.aulaquest.ai.spi.AiTurn;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.ScriptedModelProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/** Criterio 9, {@code ai-disabled} y lo que pasa al pasarse: se anota lo gastado y se cortan los siguientes. */
@IntegrationTest
class TopesIT {

	private final AiGateway gateway;
	private final Puerta puerta;
	private final JdbcTemplate jdbc;
	private final ScriptedModelProvider provider = new ScriptedModelProvider();
	private final Puerta.Reloj clock = new Puerta.Reloj("2026-12-22T23:59:00Z");
	private final UUID account = UUID.randomUUID();

	@Autowired
	TopesIT(AiGateway gateway, OrgSettings settings, QuotaCounters counters, UsageRecords usage,
			PlatformTransactionManager transactions, JdbcTemplate jdbc) {
		this.gateway = gateway;
		this.puerta = new Puerta(settings, counters, usage, transactions);
		this.jdbc = jdbc;
	}

	@Test
	void sin_fila_o_apagada_es_403_sin_llamar() {
		UUID never = UUID.randomUUID();
		UUID off = UUID.randomUUID();
		puerta.ajustes(off, false, true, AiOrgSettings.FACTORY);
		UUID noTutor = UUID.randomUUID();
		puerta.ajustes(noTutor, true, false, AiOrgSettings.FACTORY);
		Gateway own = puerta.con(provider, clock);

		for (UUID organization : List.of(never, off, noTutor)) {
			rechaza(own, organization, AiProblem.AI_DISABLED);
			// También por el bean que van a usar los otros módulos.
			assertThatThrownBy(() -> TenantScope.call(organization,
					() -> gateway.complete(new AiActor(account), Puerta.pregunta("hola"))))
					.isInstanceOfSatisfying(ProblemException.class,
							e -> assertThat(e.type()).isEqualTo(AiProblem.AI_DISABLED));
			assertThat(rows(organization)).isZero();
		}
		assertThat(provider.prompts()).isEmpty();
	}

	@Test
	void el_tope_de_llamadas_de_la_organizacion_corta_a_todos_y_a_otra_no() {
		UUID school = puerta.organizacion(limits(2, 1_000_000, "50", 10, 100_000));
		UUID other = puerta.organizacion(limits(2, 1_000_000, "50", 10, 100_000));
		Gateway own = puerta.con(provider, clock);
		pedir(own, school, UUID.randomUUID());
		pedir(own, school, UUID.randomUUID());

		assertThatThrownBy(() -> pedir(own, school, account)).isInstanceOfSatisfying(ProblemException.class, e -> {
			assertThat(e.type()).isEqualTo(AiProblem.AI_QUOTA_EXCEEDED);
			// Hasta la medianoche UTC.
			assertThat(e.properties()).containsEntry("retryAfterSeconds", 60L);
		});
		pedir(own, other, account);
		assertThat(provider.prompts()).hasSize(3);
	}

	@Test
	void los_topes_de_llamadas_y_de_tokens_del_usuario_no_cortan_a_otro() {
		Gateway own = puerta.con(provider, clock);
		UUID byCalls = puerta.organizacion(limits(100, 1_000_000, "50", 1, 100_000));
		pedir(own, byCalls, account);
		rechaza(own, byCalls, AiProblem.AI_QUOTA_EXCEEDED);
		pedir(own, byCalls, UUID.randomUUID());

		// Un pedido reserva más de 512 tokens: con 512 no entra ninguno.
		UUID byTokens = puerta.organizacion(limits(100, 1_000_000, "50", 10, 512));
		rechaza(own, byTokens, AiProblem.AI_QUOTA_EXCEEDED);
		assertThat(rows(byTokens)).isZero();
	}

	@Test
	void el_tope_de_tokens_de_la_organizacion() {
		UUID school = puerta.organizacion(limits(100, 512, "50", 10, 100_000));

		rechaza(puerta.con(provider, clock), school, AiProblem.AI_QUOTA_EXCEEDED);

		assertThat(provider.prompts()).isEmpty();
	}

	/** El costo sale de la tarifa: con un dólar por 1.000 tokens, un pedido reserva más de 0,50. */
	@Test
	void el_tope_de_costo_usa_la_tarifa() {
		UUID school = puerta.organizacion(limits(100, 1_000_000, "1.00", 10, 100_000));
		Gateway own = puerta.con(provider, clock, Puerta.Instalacion.dePrueba().conTarifa("1"));
		// Sin informar tokens, se anota la estimación entera.
		provider.answer(new ModelAnswer("Una pista.", null, null));
		var first = pedir(own, school, account);

		rechaza(own, school, AiProblem.AI_QUOTA_EXCEEDED);

		assertThat(provider.prompts()).hasSize(1);
		assertThat(jdbc.queryForObject("SELECT cost_usd FROM ai_quota_counter WHERE organization_id = ? AND scope = 'ORG'",
				BigDecimal.class, school)).isEqualByComparingTo(
						BigDecimal.valueOf(first.inputTokens() + first.outputTokens()).movePointLeft(3));
	}

	/**
	 * Se reserva lo estimado; si el proveedor gasta más, la respuesta se entrega igual, se anota lo gastado y los
	 * siguientes se cortan. El mismo tope deja pasar dos pedidos cuando el gasto es el estimado.
	 */
	@Test
	void si_el_gasto_real_pasa_el_tope_se_cortan_los_siguientes() {
		String text = "a".repeat(3_000);
		Gateway own = puerta.con(provider, clock);
		AiOrgSettings.Limits limits = limits(100, 1_000_000, "50", 10, 3_900);
		UUID honest = puerta.organizacion(limits);
		provider.answer(new ModelAnswer("Una pista.", 10, 5));
		ask(own, honest, text);
		ask(own, honest, text);

		UUID inflated = puerta.organizacion(limits);
		provider.answer(new ModelAnswer("Una pista.", 1_000_000, 5));
		ask(own, inflated, text);

		assertThatThrownBy(() -> ask(own, inflated, text)).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(AiProblem.AI_QUOTA_EXCEEDED));
		assertThat(jdbc.queryForObject("SELECT tokens FROM ai_quota_counter WHERE organization_id = ? AND scope = 'USER'",
				Long.class, inflated)).isBetween(3_000L, 4_000L);
		assertThat(provider.prompts()).hasSize(3);
	}

	/** Contado por caracteres, este pedido entraría en el tope; reservado por bytes, no. */
	@Test
	void un_texto_de_emojis_reserva_por_sus_bytes() {
		UUID school = puerta.organizacion(limits(100, 1_000_000, "50", 10, 3_000));

		assertThatThrownBy(() -> ask(puerta.con(provider, clock), school, "\uD83D\uDE00".repeat(1_000)))
				.isInstanceOfSatisfying(ProblemException.class,
						e -> assertThat(e.type()).isEqualTo(AiProblem.AI_QUOTA_EXCEEDED));
		assertThat(provider.prompts()).isEmpty();
	}

	/** Un tope guardado por encima del techo (la instalación lo bajó después) vale lo que el techo. */
	@Test
	void lo_guardado_por_encima_del_techo_vale_el_techo() {
		UUID school = puerta.organizacion(limits(100_000, 1_000_000, "50", 100_000, 100_000));
		Gateway own = puerta.con(provider, clock);
		jdbc.update("INSERT INTO ai_quota_counter VALUES (?, ?, ?, 'USER', ?, 200, 0, 0, 0, 0, 0, now())",
				UUID.randomUUID(), school, java.time.LocalDate.of(2026, 12, 22), account);

		rechaza(own, school, AiProblem.AI_QUOTA_EXCEEDED);
	}

	private static AiOrgSettings.Limits limits(int orgCalls, long orgTokens, String orgCost, int userCalls,
			long userTokens) {
		return new AiOrgSettings.Limits(orgCalls, orgTokens, new BigDecimal(orgCost), userCalls, userTokens, 15);
	}

	private void ask(Gateway own, UUID organization, String text) {
		TenantScope.run(organization, () -> own.complete(new AiActor(account), new AiRequest(AiFunction.TUTOR,
				InstructionCatalog.TUTOR, List.of(), List.of(new AiTurn(AiTurn.Role.PERSON, text)), null)));
	}

	private void rechaza(Gateway own, UUID organization, AiProblem problem) {
		assertThatThrownBy(() -> pedir(own, organization, account))
				.isInstanceOfSatisfying(ProblemException.class, e -> assertThat(e.type()).isEqualTo(problem));
	}

	private int rows(UUID organization) {
		return jdbc.queryForObject("SELECT count(*) FROM ai_quota_counter WHERE organization_id = ?", Integer.class,
				organization);
	}
}
